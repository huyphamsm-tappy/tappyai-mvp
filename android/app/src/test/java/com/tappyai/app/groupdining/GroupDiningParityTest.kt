package com.tappyai.app.groupdining

import com.tappyai.app.groupdining.data.BillRequestDto
import com.tappyai.app.groupdining.data.GroupDto
import com.tappyai.app.groupdining.data.MarkPaidRequestDto
import com.tappyai.app.groupdining.data.MemberAction
import com.tappyai.app.groupdining.data.MemberActionRequestDto
import com.tappyai.app.groupdining.data.SuggestResponseDto
import com.tappyai.app.groupdining.data.toDomain
import com.tappyai.app.groupdining.data.toRequest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Group dining G1-G7 on Android (web routes under `/api/group`, iOS `Features/GroupDining`): what the group read carries, who may do what, the bill form, the request bodies. */
class GroupDiningParityTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    private fun group(body: String) = json.decodeFromString<GroupDto>(body).toDomain()

    private val full = """
        {"id":"g1","name":"Team","creator_id":"u-lead","status":"open","suggestion":"Quán A","created_at":"2026-11-20T00:00:00Z",
         "avatar_url":"https://cdn/x.jpg","state":"creator",
         "members":[{"id":"m1","name":"Lan","budget":"100-200k","area":"Q1"}],
         "pendingRequests":[{"id":"m2","name":"Minh"}],
         "suggestion_options":[{"id":"a1b2c3d4","name":"Phở Hòa","address":"1 Lê Lợi","rating":4.5,"why":"gần","mapsLink":"https://maps/x","photoUrl":null},{"id":"","name":"no id"},{"id":"z","name":""}],
         "chosen_option":null,
         "votes":{"counts":{"a1b2c3d4":2},"voted":2,"participants":3,"majority":null,"allVoted":false,"mine":"a1b2c3d4"},
         "bill":{"payerKey":"leader","payerName":"Trưởng","totalVnd":300000,"tipVnd":30000,"items":[{"name":"Bia","amountVnd":50000,"forId":"m1"}],"excluded":[],"paid":{"m1":true},"isPayer":true,
                 "settlement":{"sharedVnd":280000,"shares":[{"id":"leader","name":"Trưởng","personalVnd":0,"dueVnd":140000},{"id":"m1","name":"Lan","personalVnd":50000,"dueVnd":190000}]}},
         "people":[{"key":"leader","name":"Trưởng"},{"key":"m1","name":"Lan"}],"myKey":"leader"}
    """.trimIndent()

    @Test fun `a creator read carries requests, cards, votes, bill, people and the picture`() {
        val g = group(full)
        assertEquals("creator", g.state)
        assertEquals(listOf("Minh"), g.pendingRequests.map { it.name })
        assertEquals("https://cdn/x.jpg", g.avatarUrl)
        assertEquals("a card with no id or no name is dropped, not the room", listOf("Phở Hòa"), g.cards.map { it.name })
        assertEquals(4.5, g.cards[0].rating!!, 0.0)
        assertEquals(2, g.votes!!.counts["a1b2c3d4"])
        assertEquals("a1b2c3d4", g.votes!!.mine)
        assertEquals(300000, g.bill!!.totalVnd)
        assertEquals(190000, g.bill!!.settlement!!.shares[1].dueVnd)
        assertEquals(listOf("leader", "m1"), g.people.map { it.key })
        assertEquals("leader", g.myKey)
    }

    @Test fun `an older server's read has none of it and reads as before`() {
        val g = group("""{"id":"g","name":"N","creator_id":"u","suggestion":null,"members":[]}""")
        assertNull(g.state); assertNull(g.bill); assertNull(g.votes); assertTrue(g.cards.isEmpty()); assertTrue(g.people.isEmpty()); assertNull(g.avatarUrl)
        assertTrue(GroupRules.seesGroup(g, "someone"))
    }

    @Test fun `a person who only has the name sees nothing else`() {
        val none = group("""{"state":"none","id":"g","name":"N"}""")
        val pending = group("""{"state":"pending","id":"g","name":"N"}""")
        assertFalse(GroupRules.seesGroup(none, "u")); assertFalse(GroupRules.seesGroup(pending, "u"))
        assertTrue(GroupRules.isPending(pending)); assertFalse(GroupRules.isPending(none))
        assertFalse(GroupRules.canVote(pending, "u")); assertFalse(GroupRules.canShowBill(pending, "u"))
    }

    @Test fun `leader and member powers`() {
        val leader = group(full)
        assertTrue(GroupRules.isCreator(leader, "other-id"))   // the server's own word
        assertFalse(GroupRules.canLeave(leader, "u-lead"))     // the leader deletes instead
        assertTrue(GroupRules.canVote(leader, "u-lead"))
        assertTrue(GroupRules.canShowBill(leader, "u-lead"))
        val member = leader.copy(state = "member", creatorId = "")
        assertFalse(GroupRules.isCreator(member, "u-member"))
        assertTrue(GroupRules.canLeave(member, "u-member"))
        assertTrue(GroupRules.canVote(member, "u-member"))
        assertFalse(GroupRules.canChoose(member, "u-member"))
        // the creator id still decides when an older server sends no state
        assertTrue(GroupRules.isCreator(leader.copy(state = null), "u-lead"))
        assertFalse(GroupRules.isCreator(leader.copy(state = null), "u-x"))
    }

    @Test fun `a tie is settled only by the leader and only before the decision`() {
        val tie = group(full).let { it.copy(votes = it.votes!!.copy(allVoted = true, majority = null)) }
        assertTrue(tie.votes!!.isTie)
        assertTrue(GroupRules.canChoose(tie, "u-lead"))
        assertFalse(GroupRules.canChoose(tie.copy(state = "member"), "u-m"))
        val decided = tie.copy(chosenOption = "a1b2c3d4")
        assertFalse(GroupRules.canChoose(decided, "u-lead"))
        assertFalse(GroupRules.canVote(decided, "u-lead"))
        assertEquals("Phở Hòa", GroupRules.chosenCard(decided)!!.name)
        val majority = tie.copy(votes = tie.votes!!.copy(majority = "a1b2c3d4"))
        assertFalse("a majority is never overridden", GroupRules.canChoose(majority, "u-lead"))
    }

    @Test fun `the bill needs two people`() {
        val g = group(full)
        assertTrue(GroupRules.canShowBill(g, "u-lead"))
        assertFalse(GroupRules.canShowBill(g.copy(people = g.people.take(1)), "u-lead"))
    }

    @Test fun `money is written and read the Vietnamese way`() {
        assertEquals("1.250.000 ₫", GroupMoney.text(1_250_000))
        assertEquals("999 ₫", GroupMoney.text(999))
        assertEquals("0 ₫", GroupMoney.text(0))
        assertEquals(1_250_000, GroupMoney.parse("1.250.000 đ"))
        assertEquals(1_250_000, GroupMoney.parse("1 250 000"))
        assertNull(GroupMoney.parse(""))
        assertNull(GroupMoney.parse("abc"))
        assertEquals(1_000_000_000, GroupMoney.parse("1000000000"))
        assertNull("above the cap", GroupMoney.parse("1000000001"))
        assertNull("too many digits", GroupMoney.parse("12345678901"))
    }

    @Test fun `the bill form builds a draft or says invalid`() {
        val ok = BillForm.draft("300.000", "", listOf(BillItemInput("  Bia ", "50000", "m1")), setOf("m2"))!!
        assertEquals(300000, ok.totalVnd); assertEquals(0, ok.tipVnd)
        assertEquals("Bia", ok.items[0].name); assertEquals("m1", ok.items[0].forId); assertEquals(listOf("m2"), ok.excluded)
        assertEquals(30000, BillForm.draft("300000", "30000", emptyList(), emptySet())!!.tipVnd)
        assertNull("no total", BillForm.draft("", "", emptyList(), emptySet()))
        assertNull("a total of 0 dong", BillForm.draft("0", "", emptyList(), emptySet()))
        assertNull("an unreadable tip", BillForm.draft("1000", "99999999999", emptyList(), emptySet()))
        assertNull("an item with no amount", BillForm.draft("1000", "", listOf(BillItemInput("x", "", "m1")), emptySet()))
        assertNull("an item with no owner", BillForm.draft("1000", "", listOf(BillItemInput("x", "10", "")), emptySet()))
        assertNull("too many items", BillForm.draft("1000", "", List(21) { BillItemInput("x", "10", "m1") }, emptySet()))
    }

    @Test fun `request bodies match the web routes`() {
        val draft = BillForm.draft("300000", "30000", listOf(BillItemInput("Bia", "50000", "m1")), setOf("m2"))!!
        val bill = json.encodeToString(BillRequestDto.serializer(), draft.toRequest())
        assertEquals("""{"totalVnd":300000,"tipVnd":30000,"items":[{"name":"Bia","amountVnd":50000,"forId":"m1"}],"excluded":["m2"]}""", bill)
        assertEquals("""{"memberKey":"m1","paid":false}""", Json.encodeToString(MarkPaidRequestDto.serializer(), MarkPaidRequestDto("m1", false)))
        assertEquals("""{"memberId":"m2","action":"approve"}""", Json.encodeToString(MemberActionRequestDto.serializer(), MemberActionRequestDto("m2", MemberAction.Approve.wire)))
        assertEquals(listOf("approve", "decline", "remove"), MemberAction.entries.map { it.wire })
    }

    @Test fun `a suggestion answer carries the cards and keeps the text`() {
        val r = json.decodeFromString<SuggestResponseDto>("""{"suggestion":"Gợi ý","options":[{"id":"a","name":"Quán"},{"name":"x"}]}""")
        assertEquals("Gợi ý", r.suggestion)
        assertEquals(listOf("Quán"), r.options.mapNotNull { it.toDomain() }.map { it.name })
        assertTrue(json.decodeFromString<SuggestResponseDto>("""{"suggestion":"t"}""").options.isEmpty())
    }
}
