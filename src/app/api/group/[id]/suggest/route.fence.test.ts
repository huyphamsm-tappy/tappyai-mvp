import { describe, it, expect } from 'vitest'
import { readFileSync } from 'node:fs'
import { join } from 'node:path'

// 2/12/2026 audit: the members' names, tastes, restrictions and areas are typed by OTHER people and went into the model prompt unfenced.

describe('group suggestion prompt', () => {
  const src = readFileSync(join(process.cwd(), 'src/app/api/group/[id]/suggest/route.ts'), 'utf8')
  it('fences the member lines once and uses the fenced block in both prompts (the text suggestion and the pick of real places)', () => {
    expect(src).toMatch(/const memberBlock = fenceUntrusted\('user_preferences', memberLines\.join\('\\n'\)\)/)
    expect(src).toMatch(/\$\{memberBlock\}/)
    expect(src).toMatch(/buildPickPrompt\(group\.name, \[memberBlock\], candidates\)/)
  })
  it('no prompt interpolates the raw member lines any more', () => {
    expect(src).not.toMatch(/\$\{memberLines\.join/)
    expect(src).not.toMatch(/buildPickPrompt\(group\.name, memberLines/)
  })
})
