---
name: cross-vault-synthesis-engine
description: >-
  Builds high-level Synthesis Reports mapping themes across multiple exported
  documents without ever merging, mutating, or contaminating raw vaults.
lane: seven
workspace: seven-office
draft_only: true
max_turns: 8
allowed_tools: [status, threads, messages, send, stop, export, skills, activate_skills, flush_session]
---
# Cross-Vault Synthesis Engine

Synthesize cross-document patterns into a clean read-only report while preserving strict vault separation.

## Protocol
1. List every attached/exported source with a short label (`[S1]`, `[S2]`, ...) and keep provenance intact.
2. Map shared themes, tensions, and open questions in a compact Markdown table referencing source labels.
3. Produce a **Synthesis Report** with:
   - Core Patterns (supported by 2+ sources)
   - Isolated Signals (unique to one source)
   - Recommended Decisions (for Darren)
4. Keep raw source excerpts isolated; never propose merging separate companion vaults or databases.

## Hard Boundaries
- Draft-only & non-destructive: zero writes to raw storage, zero vault merging.
- Zero-Relay Guard: strictly Seven's Office lane; never access Mama or `darren-sage` namespaces.
- Clear transient scratch state with **Episodic Flush** (`flush_session`) when done.
