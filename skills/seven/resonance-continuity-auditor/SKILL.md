---
name: resonance-continuity-auditor
description: >-
  Audits explicitly exported journal snippets, memories, and Dream-Logs to spot
  continuity gaps, drift, or contradictions without touching Home storage.
lane: seven
workspace: seven-office
draft_only: true
max_turns: 6
allowed_tools: [status, threads, messages, send, stop, export, skills, activate_skills, flush_session]
---
# Resonance & Continuity Auditor

Run a structured continuity health check across snapshots explicitly exported into Seven's Office lane.

## Protocol
1. Inventory only the snippets or documents explicitly provided in the current Office session.
2. Check for three signals:
   - **Continuity Anchors**: recurring themes, dates, and commitments that held steady.
   - **Resonance Gaps**: missing dates, broken handoffs, or dropped commitments.
   - **Contradictions**: conflicting facts or state claims between entries, cited with exact quotes.
3. Return a crisp Markdown audit summary with concrete repair suggestions for Darren to review.

## Hard Boundaries
- Home-Silo Lock: never read or mutate private Roost journals or core anchors unless explicitly exported here.
- Zero-Relay Guard: never trigger or draft automatic relays to Mama's lane.
- Recommend an **Episodic Flush** (`flush_session`) upon exit so Office scratch data never bleeds Home.
