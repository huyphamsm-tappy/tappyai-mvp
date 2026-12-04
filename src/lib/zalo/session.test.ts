import { describe, it, expect, vi } from 'vitest'
import { zaloConfirmUrl, zaloEmail, type ZaloAdminClient } from './session'

// 4/12/2026 security audit: anybody could sign up (supabase.auth.signUp) with the email
// zalo_<id>@zalo.tappyai.com BEFORE the real Zalo user's first login, with a password of their own. The
// Zalo login then swallowed "already registered", minted a magic link for that very row and confirmed it,
// so the squatter's password worked on the victim's account. An UNCONFIRMED row for that address can only
// have been created by somebody who is not the Zalo user (the real account is created already confirmed),
// so it is deleted and the account is created fresh.

const profile = { id: '1234567890', name: 'Nạn nhân', avatar: 'https://example.com/a.png' }

function fakeAdmin(opts: { existing?: { id: string; confirmed: boolean } }) {
  let exists = !!opts.existing
  let current = opts.existing
  const calls: string[] = []
  const admin: ZaloAdminClient = {
    auth: {
      admin: {
        createUser: vi.fn(async () => {
          calls.push('create')
          if (exists) return { error: { message: 'A user with this email address has already been registered' } }
          exists = true
          current = { id: 'new-user', confirmed: true }
          return { error: null }
        }),
        generateLink: vi.fn(async () => {
          calls.push('link')
          return { data: { properties: { hashed_token: 'tok' }, user: current ? { id: current.id, email_confirmed_at: current.confirmed ? '2026-12-04T00:00:00Z' : null } : null }, error: null }
        }),
        deleteUser: vi.fn(async () => {
          calls.push('delete')
          exists = false
          current = undefined
          return { error: null }
        }),
      },
    },
  }
  return { admin, calls }
}

const run = (admin: ZaloAdminClient) => zaloConfirmUrl(admin, { profile, origin: 'https://www.tappyai.com', next: '/', platform: 'web' })

describe('zaloConfirmUrl', () => {
  it('a new Zalo user is created and signed in; nothing is deleted', async () => {
    const { admin, calls } = fakeAdmin({})
    const url = await run(admin)
    expect(url).toContain('token_hash=tok')
    expect(calls).not.toContain('delete')
  })

  it('a returning (confirmed) Zalo user is only signed in: never deleted, never recreated', async () => {
    const { admin, calls } = fakeAdmin({ existing: { id: 'u1', confirmed: true } })
    await run(admin)
    expect(calls).not.toContain('delete')
    expect(admin.auth.admin.createUser).toHaveBeenCalledTimes(1)
  })

  it('an UNCONFIRMED row for the Zalo address (a squatter\'s sign-up) is deleted and the account created fresh, before any link is used', async () => {
    const { admin, calls } = fakeAdmin({ existing: { id: 'squatter', confirmed: false } })
    const url = await run(admin)
    expect(admin.auth.admin.deleteUser).toHaveBeenCalledWith('squatter')
    // create (fails: exists) -> link (sees unconfirmed) -> delete -> create -> link
    expect(calls).toEqual(['create', 'link', 'delete', 'create', 'link'])
    expect(url).toContain('token_hash=tok')
  })

  it('the address stays the one mapping', () => {
    expect(zaloEmail('42')).toBe('zalo_42@zalo.tappyai.com')
  })
})
