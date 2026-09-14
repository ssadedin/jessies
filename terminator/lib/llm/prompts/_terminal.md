## Terminal

This is a {{screen_kind}}. The window title is "{{title}}". {{#selection_only}}The user selected the text below to focus on it, so it's only part of what's in the terminal. The line the cursor is on is:

<cursor_line>
{{cursor_line}}
</cursor_line>

The selected text follows, oldest line first.{{/selection_only}}{{^selection_only}}The terminal text follows, oldest line first; the last line is where the cursor is.{{/selection_only}}

<terminal>
{{screen}}
</terminal>
