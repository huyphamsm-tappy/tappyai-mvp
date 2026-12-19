package com.tappyai.app.deals

import com.tappyai.app.deals.data.DealsRepository
import com.tappyai.core.common.StringProvider
import com.tappyai.core.common.UiState
import com.tappyai.core.logging.LoggerProvider
import com.tappyai.core.network.NetworkError
import com.tappyai.core.network.NetworkResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Owner UAT 30/11/2026: "Deals has no deal at all, unlike web and iOS". The feed is empty today, so the
 * page must still show the booking-partner cards; a failure of one list must not hide the other, and
 * only both failing is an error (iOS `DealsViewModel.load`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DealsPartnersViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)

    @After fun tearDown() = Dispatchers.resetMain()

    private val cards = listOf(
        DealPartnerCard("vexere", "Vexere", "deals.partner.vexere", "https://vexere.com"),
        DealPartnerCard("agoda", "Agoda", "deals.partner.agoda", "https://www.agoda.com"),
    )

    private class Repo(
        val deals: NetworkResult<List<Deal>>,
        val partners: List<DealPartnerCard>,
    ) : DealsRepository {
        override suspend fun getDeals() = deals
        override suspend fun getPartnerCards() = partners
        override suspend fun recordClick(dealId: String) = Unit
    }

    private fun viewModel(repository: DealsRepository) = DealsViewModel(
        repository = repository,
        logger = object : LoggerProvider {
            override fun d(tag: String, message: String) = Unit
            override fun i(tag: String, message: String) = Unit
            override fun w(tag: String, message: String, throwable: Throwable?) = Unit
            override fun e(tag: String, message: String, throwable: Throwable?) = Unit
        },
        stringProvider = object : StringProvider {
            override fun get(resId: Int) = "error"
            override fun get(resId: Int, vararg args: Any) = "error"
        },
    )

    @Test
    fun `an empty deals feed still has the partner cards`() = runTest {
        val vm = viewModel(Repo(NetworkResult.Success(emptyList()), cards))
        vm.onLanguageResolved(true)
        advanceUntilIdle()
        assertTrue(vm.uiState is UiState.Empty)
        assertEquals(listOf("vexere", "agoda"), vm.partners.map { it.providerId })
    }

    @Test
    fun `a failed deals feed with partners is not an error`() = runTest {
        val vm = viewModel(Repo(NetworkResult.Error(NetworkError.NoConnectivity), cards))
        vm.onLanguageResolved(true)
        advanceUntilIdle()
        assertTrue(vm.uiState is UiState.Empty)
        assertEquals(2, vm.partners.size)
    }

    @Test
    fun `only both lists failing is an error`() = runTest {
        val vm = viewModel(Repo(NetworkResult.Error(NetworkError.NoConnectivity), emptyList()))
        vm.onLanguageResolved(true)
        advanceUntilIdle()
        assertTrue(vm.uiState is UiState.Error)
    }

    @Test
    fun `an empty feed and no partner is the plain empty state`() = runTest {
        val vm = viewModel(Repo(NetworkResult.Success(emptyList()), emptyList()))
        vm.onLanguageResolved(true)
        advanceUntilIdle()
        assertTrue(vm.uiState is UiState.Empty)
        assertTrue(vm.partners.isEmpty())
    }
}
