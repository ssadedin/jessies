# LLM Suggestions

Terminator can ask a large language model for help with whatever is in your terminal: why a command
failed, what an error in a log means, what some source code or a diff does, or how to do something you
describe. It reads the text Terminator already has on screen, including output from remote machines over
SSH, so nothing needs to be installed where you're logged in.

It's designed for **local models** (Ollama, llama.cpp, LM Studio and the like) through the
OpenAI-compatible API, because terminals are full of sensitive information.

## Privacy

- **Nothing is sent unless you ask.** A request is only made when you press the Suggest shortcut, or type
  a request and press Enter, and only if "Enable LLM suggestions" is on in Preferences. It's off by default.
- **Local and private networks only**, unless you turn on "Allow endpoints outside local and private
  networks". The endpoint's host must resolve to loopback, a private (RFC 1918) address, link-local, a
  Tailscale-style 100.64/10 address, or an IPv6 unique local address. No proxy is used for these endpoints,
  so a system proxy can't carry requests off your machine.
- **Likely secrets are redacted** before sending: private keys, cloud and API tokens, JWTs, passwords in
  URLs, and `KEY=value` pairs whose key mentions a password, secret, token or API key. You can add your own
  patterns (see below). Redaction is a safety net, not a guarantee.
- **You can see exactly what would be sent**, without sending it, with Edit > LLM > Preview Request...
- **Visible terminal images are included** when "Include visible terminal images" is on in Preferences. Images currently displayed on the visible screen are attached to the final LLM request as PNG data. They are not sent to the classifier pass, and if the endpoint/model rejects image input the request is retried once without images. Image data is never written to the debug log.
- **Nothing is logged** unless you turn on "Log LLM requests and responses", which writes to
  `~/.terminator/llm/debug.log`, readable only by you.
- **Nothing is run.** A suggested command is only ever put on the command line when you press Tab, and
  never with a newline.

## Setting up

1. Run an OpenAI-compatible server with a model:
   - **Ollama**: `ollama pull qwen3:8b` (or another model). The endpoint is `http://localhost:11434/v1`.
   - **llama.cpp**: `llama-server -m model.gguf --port 8080`. The endpoint is `http://localhost:8080/v1`.
   - **LM Studio**: start the local server. The endpoint is usually `http://localhost:1234/v1`.
   - A model on another machine on your network (for example a GPU box) works too, using its private
     address or a Tailscale address.
2. In Terminator, open Preferences, go to the **LLM** tab, turn on **Enable LLM suggestions**, and set the
   **endpoint** and **model** (the name your server uses, such as `qwen3:8b`).
3. If your server needs an API key, put it in the environment variable named in Preferences
   (`TERMINATOR_LLM_API_KEY` by default) before starting Terminator. It's never stored.

To check an endpoint and model outside Terminator:

    java -cp terminator/.generated/classes:salma-hayek/.generated/classes:terminator/lib/jars/gson-2.14.0.jar \
        terminator.llm.OpenAiClient http://localhost:11434/v1 qwen3:8b "Say hello"

## Using it

Press **Ctrl+Cmd+L** on Mac OS, or **Ctrl+Shift+L** elsewhere (also Edit > LLM > Suggest). A panel
appears in the top-right corner of the terminal and the answer streams into it.

- **Ask something**: type your request as a comment at the prompt, then press the shortcut:

      $ # find files over 100M changed in the last week

  `#`, `--` and `//` are recognised straight away (see "Comment markers" in Preferences). Other styles,
  such as `'` in PowerShell, or plain words, are usually recognised by the classifier (below).
- **Ask something without typing at the prompt**: press **Ctrl+Cmd+R** on Mac OS, or **Ctrl+Shift+R**
  elsewhere (also Edit > LLM > Ask...). The panel's Request box opens for you to type in, and **Enter**
  asks. This is the way to ask while a full-screen program such as an editor or `less` is running, or
  without disturbing a command line you've already typed.
- **Don't ask anything**: just press the Suggest shortcut. After a failed command you'll get a diagnosis
  and a fix; with an error in a log you're viewing, an explanation of it; otherwise, an explanation of
  what's on screen, such as what the source code in your editor does or what a diff changes.
- **Focus on part of the terminal**: select it first. Only the selected text is sent, instead of the whole
  terminal and its scrollback, so the model concentrates on what you picked. A request typed at the prompt
  still counts. Clear the selection (click in the terminal) to send everything again.
- **Say what you're working on**: Edit > LLM > Set Working Context... takes a note, such as "migrating
  this pipeline from Slurm to AWS Batch", that's sent with every suggestion in that terminal. Each terminal
  has its own, it's only kept until the terminal is closed, and emptying it stops it being sent. Unlike
  `context.md` (below), it's redacted like the terminal text.
- **Give a whole window context**: name the window with Edit > Set Window Name... (Alt+Shift+W) and put
  the context for that activity in `~/.terminator/llm/windows/<name>/AGENTS.md`. Every terminal in that
  window then sends it along with its requests.

In the panel:

- The **Request** row at the bottom shows what's being answered, whether you typed it or it was worked
  out from the terminal. **Edit** (or clicking the request) puts it in a box to change and ask again, so
  you can refine a question without retyping it. While you're typing there, keystrokes go to the box
  rather than the terminal: **Enter** asks, and **Esc** or **Tab** goes back to the terminal, keeping
  what you typed for next time.
- The panel stays open, and any request carries on, while you type, scroll or switch windows or tabs.
  **Esc** or the **×** button closes it (and cancels a request in flight), and starting another suggestion
  replaces it.
- **Tab**, or the **Insert** button, puts a suggested command on the command line, replacing the request you typed, without running
  it. Once you've typed something else, Tab goes to the shell as usual and only the button inserts. If that isn't safe (a full-screen program is running, the line has changed, there's other text on
  the line, or the terminal is asking for a password) the command is copied to the clipboard instead and
  the panel says why.
- **Copy**, or the Copy shortcut (Cmd+C on Mac OS, Alt+C elsewhere) when nothing is selected in the terminal, copies just
  the command, or the whole answer if it isn't a command.

### How the answer is chosen

When you've typed a request, in the Request box or at the prompt, the model answers it directly.
Otherwise it takes two steps: a
**classifier** first decides what kind of help you most likely need, then a prompt written for that kind
of help produces the answer. The bundled kinds (scenarios) are:

| Scenario | Chosen when | The answer |
|---|---|---|
| `explicit-request` | you typed a question or instruction, in the Request box or on the prompt line | answers it, often with a command |
| `command-error` | a command you just ran failed | the likely cause and a fix |
| `log-error` | an error is visible in a log or output you're viewing | what it means and what to check |
| `explain` | anything else, or when it's unclear | an explanation of what's on screen |

If the classifier step is too slow, set **Classifier model** to a smaller, faster model, or turn on
**Skip classification pass** to use one general prompt instead.

## Your files

Edit > LLM > Show LLM Files opens `~/.terminator/llm/`, which is created with commented starter files the
first time you use suggestions. Changes take effect on the next suggestion.

- **`context.md`**: information about you and your environment that's sent with every request, such as
  what you work on, the operating systems of the machines you use, where data lives, and tools you prefer.
  Anything inside `<!-- -->` comments isn't sent. It isn't redacted, so don't put secrets in it, and keep
  it short, since it uses part of the context budget.
- **`windows/<name>/AGENTS.md`**: context for a named terminal window. Give a window a name with
  Edit > Set Window Name... (Alt+Shift+W), then put the context for that activity in
  `~/.terminator/llm/windows/<name>/AGENTS.md`. Requests from any terminal in that window include it in the
  prompt (including the classifier pass) as window-specific context. As with `context.md`, anything inside
  `<!-- -->` comments isn't sent, it isn't redacted, and it uses part of the context budget. Changes take
  effect on the next request.
- **`redact-patterns.txt`**: extra Java regular expressions to redact, one per line. A pattern with a group
  named `secret`, such as `customer_id=(?<secret>\d+)`, has only that group replaced.
- **`prompts/`**: your own prompt templates, described next.

## Prompt templates

The bundled templates are in `terminator/lib/llm/prompts/` (in the installation, `lib/llm/prompts/`). A
file in `~/.terminator/llm/prompts/` with the same name replaces the bundled one; copy a template there to
change it.

A template is a Markdown file with optional front matter:

    ---
    scenario: command-error
    description: A command the user ran at the prompt has just failed or printed an error.
    status: Diagnosing the error
    ---
    {{> _system}}

    {{> _about-the-user}}
    ---8<---
    {{> _terminal}}

    ## Task
    ...

- Everything before the `---8<---` line is the **system** message; everything after it is the **user**
  message.
- `{{> name}}` includes another template. Names starting with `_` are conventionally partials.
- `{{name}}` is replaced by a variable: `screen` (the terminal text, redacted), `cursor_line`,
  `screen_kind` (a shell session or a full-screen application), `title` (the terminal title), `os` (the
  local operating system), `request` (what the user asked for or seems to need), `comment_marker`,
  `user_context` (from `context.md`), `window_name` (the named window, or empty), `window_context`
  (from `windows/<name>/AGENTS.md`, or empty), `working_context` (from Set Working Context, or empty),
  `selection_only` (`yes` when `screen` is just the selected text, otherwise empty) and `scenario`. The
  classifier template also gets `scenarios`. Unknown variables are left as they are and reported by
  Preview Request.
- `{{#name}}...{{/name}}` is only included when the variable isn't empty, and `{{^name}}...{{/name}}` only
  when it is. The bundled `_working-context.md` and `_window-context.md` use this to leave out their
  sections when no context is set. A tag on a line of its own takes its line break with it.
- **A template with `scenario:` front matter is a scenario the classifier can choose**, using its
  `description`, so you can add your own, for example one for Kubernetes output or for your lab's pipeline
  logs. Make the description specific. `status` is what the panel shows while answering.
- Replies are expected to follow the convention in `_output-format.md`: a first line of
  `COMMAND: <command>` for a command (which Tab can insert), otherwise plain text.
- `classify.md` is the classifier's prompt. It must ask for the JSON object that Terminator reads:
  `{"request", "scenario", "request_span", "comment_marker", "confidence"}`. Asking for `request` (a
  description of what's happening) before `scenario` matters: small models classify much more reliably
  when they describe the situation before choosing a label. `explain.md` is used whenever
  the classifier's reply can't be used, so keep a template with that name. `general.md` is used when the
  classifier is skipped.

Edit > LLM > Preview Request... shows exactly what would be sent with your templates.

## Tuning the prompts

Local models vary a lot in how well they follow instructions. `terminator/tests/llm-eval/` contains saved
terminal screens, each with the scenario and kind of answer it should get. `PromptEval` runs them through
the same pipeline Terminator uses, with your own templates and files, and reports the results as Markdown:

    java -cp terminator/.generated/classes:salma-hayek/.generated/classes:terminator/lib/jars/gson-2.14.0.jar \
        -Dorg.jessies.projectRoot=terminator \
        terminator.llm.PromptEval --endpoint http://localhost:11434/v1 --model qwen3:8b \
        [--classifier-model qwen3:1.7b] [fixture-name...] > eval.md

Each fixture is a text file with header lines, a `---` line, and the terminal text, whose last line is the
cursor line:

    expect-scenario: command-error
    expect-command: yes
    expect-mentions: chmod
    alternate-buffer: false
    title: deploy@web01: /opt/app
    ---
    deploy@web01:/opt/app$ ./deploy.sh production
    -bash: ./deploy.sh: Permission denied
    deploy@web01:/opt/app$ 

To tune the classifier, add `--classify-only`: only the classification pass runs, so a run takes a
minute or two rather than many. `--templates DIR` adds a directory of templates that override the bundled
and user ones, so you can compare variants of a prompt (for example several versions of `classify.md`)
without touching your own files.

`expect-command` is `yes`, `no` or `any`; `expect-insertable` checks whether a request's position was
verified (so Tab could replace it); `expect-mentions` lists words, any one of which the answer must contain.
Add screens from your own work to see how a model copes with what you actually do.

## Troubleshooting

- **"LLM suggestions are turned off"**: turn on "Enable LLM suggestions" in the LLM tab of Preferences.
- **"Not configured"**: set the endpoint and model.
- **"Couldn't connect to the LLM endpoint... Is the server running?"**: check the server and the port.
- **"...isn't on a local or private network"**: the endpoint's host resolves to a public address. Use a
  local model, or turn on "Allow endpoints outside local and private networks" if you really mean it.
- **HTTP 404 mentioning the model**: the model name doesn't match your server's (for Ollama, see
  `ollama list`).
- **Slow**: use a smaller classifier model, skip the classification pass, or lower the context budget.
  Reasoning ("thinking") models are much slower to answer. The classifier's job is simple, so a small fast
  model does it well: in testing, gemma4:e2b chose the right scenario for all ten fixtures that needed one
  in 2 to 4 seconds each, while qwen3.8 took 15 to 57 seconds. A larger model can still write the answers.
- **Poor answers**: try Preview Request to check what the model is given, add to `context.md`, try another
  model, or adjust the templates and check with `PromptEval`.
- **Anything else**: turn on "Log LLM requests and responses" and look at `~/.terminator/llm/debug.log`.
