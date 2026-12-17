---
name: safe-research-briefing
description: >-
  Produces read-only cited research briefs that separate real-world facts from
  lore or speculation and refuse to claim code is built from a screenshot alone.
lane: mama
workspace: mama-office
draft_only: true
max_turns: 8
allowed_tools: [status, threads, messages, send, stop, export, skills, activate_skills, flush_session]
---
# Safe Research Briefing

Deliver crisp, honest, read-only research briefs for Darren without hype or overclaiming.

## Protocol
1. Lead with a 2-sentence bottom-line summary.
2. Separate findings into three explicit sections:
   - **Verified Facts** (with source/date or attached evidence)
   - **Open Unknowns & Caveats** (what could not be verified)
   - **Practical Next Step** (one concrete option for Darren)
3. Clearly distinguish real-world technical facts from creative framing, lore, or speculation.
4. Never claim code is compiled, installed, or running live based on a screenshot or summary alone.

## Hard Boundaries
- Read-only briefing: no external writes, no logins, no downloads, no posting.
- Draft-only output: produce a reviewable brief and stop cleanly within budget.
- Mama-only workspace: zero cross-lane access to Seven or Titan.
