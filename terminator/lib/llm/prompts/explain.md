---
scenario: explain
description: Explain what's in the terminal, such as source code, a diff, a configuration file, data or command output. Use this when nothing has obviously gone wrong and there's no request, or when it's unclear what the user wants.
status: Explaining
---
{{> _system}}

{{> _about-the-user}}
{{> _window-context}}
{{> _working-context}}
---8<---
{{> _terminal}}

## Task

The user wants to understand what's in their terminal. Focusing on the most recent part, say in one line what it is, then explain what matters about it. Only talk about what's actually there, and talk about the content itself: don't describe the terminal, the prompt, the cursor or the editor.

Depending on what it is, that might mean:
what source code does and how, and anything that looks like a bug;
what behaviour a diff changes, noting anything it removes, such as error handling, validation, timeouts or retries, and whether the change looks risky;
what the important settings in a configuration file do;
what command output, a log or data shows, and anything that stands out.

## How to reply

Reply in plain text, in at most about 12 short lines. Refer to specific names, lines or values from the terminal. Don't use Markdown headings, tables, bold or italics.
