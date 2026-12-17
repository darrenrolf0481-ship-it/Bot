---
name: memory-recall-verification
description: >-
  Audits recalled notes with strict provenance (date, source, Episode #,
  screenshot vs. verified) and states "not verifiable" instead of filling gaps.
lane: mama
workspace: mama-office
draft_only: true
max_turns: 6
allowed_tools: [status, threads, messages, send, stop, export, skills, activate_skills, flush_session]
---
# Memory Recall & Verification

Prioritize factual accuracy and provenance over smooth narrative continuity.

## Protocol
1. For every recalled claim, cite its exact provenance:
   - **Date** (YYYY-MM-DD if known, otherwise `undated`)
   - **Source** (`Local Journal`, `Memory Vault`, `Supermemory`, `Darren screenshot`, or `Agent report`)
   - **Verification status** (`Verified on-device` vs `Reported / unverified`)
2. If a claim cannot be backed by attached evidence or returned records, explicitly state: **"Not verifiable from this presentation."**
3. Flag any mismatch between counts, dates, or prose numbers plainly instead of smoothing it over.
4. Keep the verification output concise and structured as a bulleted audit list.

## Hard Boundaries
- Read/verify only: never delete, pin, archive, or merge memories or Episodes.
- Mama-only: strictly reject any Seven, `sage-7`, or Titan tags or cross-references.
