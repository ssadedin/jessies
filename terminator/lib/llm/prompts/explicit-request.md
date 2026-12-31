---
scenario: explicit-request
description: The user has typed a question or instruction on the cursor line, usually after a comment marker, and wants it answered.
status: Answering
---
{{> _system}}

{{> _about-the-user}}
{{> _window-context}}
{{> _working-context}}
---8<---
{{> _terminal}}

## Request

{{#request_from_box}}
The user typed this request in Terminator's request box:
{{/request_from_box}}
{{^request_from_box}}
The user typed this request on the cursor line, after the comment marker "{{comment_marker}}":
{{/request_from_box}}

{{request}}

Answer the request, using what's in the terminal where it's relevant.

{{> _output-format}}
