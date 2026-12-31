# Terminal Graphics Protocol Support — Design Proposal

Status: phase 1 implemented · Branch: `feat-graphics`

## 1. Summary

Terminator should implement the **Kitty graphics protocol** (`ESC _ G ... ESC \`), using a deliberately small but useful subset of the specification.

The target is that common terminal image tools work out of the box:

- `kitten icat image.png`
- `chafa -f kitty image.png`
- image previews in file managers and editors that use the protocol
- simple applications that transmit their own RGB/RGBA pixels or PNG data

The implementation should support:

- direct transmission of raw RGB, raw RGBA and PNG data
- zlib-compressed raw data (clients such as `kitten icat` use this by default for non-PNG input)
- chunked transmission (`m=1`)
- transmit (`a=t`), transmit-and-display (`a=T`), place (`a=p`), delete (`a=d`) and query (`a=q`)
- image IDs, placement IDs, image numbers, replacement and deletion
- source rectangles, cell-relative offsets, scaling to cells, cursor movement, and simple z-ordering
- the protocol's query handshake, so clients can detect support and fall back cleanly

It should explicitly not support, in the first version:

- filesystem, temporary-file or shared-memory transmission (`t=f/F/t/T/s/S`)
- animation frames and playback (`a=f/a/c`)
- Unicode placeholder / virtual placements (`U=1`) and relative placements (`P/Q/H/V`)
- indexed-colour image formats (`f=8/16`), Zstandard compression (`o=s/p`), the image-read action, or advanced feature queries
- Sixel and the iTerm2 inline-image protocol

This keeps the useful part of the protocol while avoiding file-access security policy, animation timers, maintaining image positions in the text reflow model, and a second full graphics decoder. Clients that need the omitted transmission methods fall back to direct transmission; clients that need animation or Unicode placeholders still display the base image, or fail that optional command without breaking the terminal.

## 2. Research: how other terminals do it

### 2.1 The protocols that exist

Three families are in use today:

| Protocol | Transport | Strengths | Costs / limitations |
| --- | --- | --- | --- |
| **Kitty graphics** | APC `ESC _ G ... ESC \` | PNG and raw pixels, alpha, image IDs/placements, source rects, z-order, chunking, text-relative placement, queries, modern client support | Larger specification; multiple optional features (files, SHM, animation, placeholders) |
| **Sixel** | DCS `ESC P ... q ... ESC \` | Older and supported by many terminals; good for compatibility with legacy image viewers | Palette-based raster format, no native PNG/alpha/placement IDs/z-order, poor text integration; requires a separate decoder and palette handling |
| **iTerm2 inline images** | OSC 1337 | Simple for one image at a time | Proprietary, mostly Apple-terminal focused, no general placement/z-order model |

The Kitty protocol is now implemented by Kitty itself, Ghostty, WezTerm, Konsole, Warp and others, and is used by a broad set of TUIs and image viewers. Supporting it once buys compatibility with both simple image viewers and applications that compose images with text and multiple placements. Supporting Sixel as well would add a separate decoder and renderer for a format that cannot express the same text-relative features, so it is not part of this proposal.

### 2.2 Kitty (reference implementation)

Kitty's specification and C implementation are the reference for the protocol. The features relevant to this design are:

- transport is an APC string: `ESC _ G <key=value,...> ; <base64 payload> ESC \`
- image data can be direct, a regular file, a temporary file or POSIX shared memory
- formats are RGB (`f=24`), RGBA (`f=32`), PNG (`f=100`), plus newer indexed formats
- zlib compression (`o=z`) is supported; Zstandard (`o=s/p`) is newer
- large images are split across multiple APC messages using `m=1`
- data is stored once under an image ID, and an image can have many placements (each with an optional placement ID)
- placements are positioned at the current cursor cell, with pixel offsets inside the cell, optional source rectangle, optional cell dimensions, and a z-index
- deleting placements can be done by image, placement, cell, row, column, z-index, or id range; uppercase variants also free image data
- query action `a=q` is used for capability detection; responses are APC messages written back to the child process
- images scroll with text; alternate-screen and clear/reset have defined interactions
- the implementation enforces a 320 MB storage limit per buffer and a 10,000-pixel dimension limit

Kitty also implements the more complex optional features: multiple transmission media with path validation and verified-file tokens, animations, Unicode placeholders, relative placements, indexed colour images and an image read action. Those are deliberately not required for a simple implementation.

One practical detail from Kitty's own client is important: `kitten icat` queries direct/file/SHM support and falls back to direct streaming when file/SHM are unsupported. For non-PNG input it converts the image to raw RGB/RGBA and compresses payloads larger than 2 KB with zlib unless Zstandard has been negotiated. Therefore direct transmission alone is not enough for `icat` compatibility with JPEG/GIF/WebP input; zlib decompression is part of the useful minimum.

### 2.3 Ghostty

Ghostty's graphics implementation is a clean-room Zig implementation and is the closest architectural model for Terminator's desired scope:

- `graphics_command.zig` parses the control list as single-letter keys and feeds a streaming parser; the payload is collected separately and has an explicit maximum size
- `graphics_image.zig` decodes PNG and decompresses zlib, validates dimensions and data length, then stores decoded RGBA pixels; PNG dimensions are checked before decoding so a malformed image cannot force an unbounded allocation
- `graphics_storage.zig` keeps image data and placements in a per-screen store, with a 320 MB total limit, a 10,000-pixel maximum dimension and eviction of the oldest/unreferenced images
- placements are attached to terminal "pins" (positions in the screen/history row model), so scrolling, scrollback trimming, resizing and alternate-screen operations move or prune placements automatically
- the core `ImageStorage` currently restricts transmission to direct data by default; file, temporary-file and shared-memory media are gated behind `LoadingImage.Limits`
- the source comments explicitly note that the implementation is functional but not highly optimised, which reinforces that a simple first version is reasonable

Ghostty also implements animation, Unicode placeholders and relative placements. Those features are extensive and are not a good first target.

### 2.4 WezTerm

WezTerm implements Kitty graphics alongside Sixel and iTerm2 images:

- the parser lives in `termwiz`; terminal state stores decoded image data in a map by image ID and tracks placements separately
- images are attached to terminal cells (`ImageCell` with a z-index), so attachment to cells gives scrolling and deletion natural semantics
- a 320 MB memory budget prunes unreferenced image data
- chunked Kitty transmissions are coalesced before decoding
- PNG decoding and zlib decompression use existing Rust image/compression crates

This is another confirmation that the important design decision is to attach placements to the text model rather than keeping screen pixel coordinates. WezTerm also shows the value of a clean protocol abstraction, even when one protocol is implemented first.

### 2.5 What clients actually send

Checking the common clients narrows the useful subset:

- **`kitten icat`** sends direct PNG or RGB/RGBA, uses zlib for compressed raw data, chunks large payloads, uses image IDs/placements, and queries direct/file/SHM and Zstandard support. Its Unicode-placeholder mode is optional and falls back to normal placement.
- **Chafa** uses direct RGBA chunks with `a=T`, `f=32`, `s/v`, `c/r`, `m=1`, `q=2`, and optionally Unicode placeholders. It selects Kitty from terminal identification rather than the protocol query in the source reviewed, so Terminator should not spoof `TERM=xterm-kitty`; users can select `chafa -f kitty`. The protocol implementation should still support the direct chunks Chafa sends.
- **Image viewers and TUIs** generally use PNG/raw direct data, chunking, IDs and simple placement/deletion. Unicode placeholders are valuable for embedding images inside text applications, but for a first version direct placements cover the basic image-preview use case.

## 3. Proposed Terminator architecture

### 3.1 Where the existing code creates constraints

Terminator is a Java/Swing terminal emulator. The relevant existing structure is:

- `TerminalControl` reads UTF-8 characters from the PTY on a reader thread, parses escape sequences, and queues `TerminalAction`s to be performed on the Swing event dispatch thread (EDT).
- `EscapeParser` recognises CSI (`ESC [`) and OSC (`ESC ]`) and stores the whole sequence in a `StringBuilder`. It does not recognise APC (`ESC _`), so today an APC sequence would be misparsed as text.
- `TerminalModel` stores a list of `TextLine` objects. Scrolling and alternate-buffer switching move and replace those `TextLine` objects; there is no line re-wrapping in Terminator.
- `TerminalView.paintComponent` paints text lines using Java2D (`Graphics2D`) and already has all cell geometry (`getCharUnitSize`, insets, scrollable view).
- `TerminalControl` sends responses to the child through the PTY writer executor (`sendUtf8String`), which is also used by OSC 52 and device-status reports.
- `TerminalLogWriter` logs the raw character stream to `~/.terminator/logs` by default. Image payloads must not be written to those logs.
- `JTerminalPane` sends `TIOCSWINSZ` with `ws_xpixel`/`ws_ypixel` set from the viewport size, which includes the terminal view's border insets and therefore is not an exact multiple of the character cell size. Graphics clients use this to calculate cell size.

The design below fits these constraints without replacing the model or renderer.

### 3.2 Package and responsibilities

Add a new package, `terminator.graphics`, plus small integration hooks in the existing classes:

| Component | Responsibility |
| --- | --- |
| `GraphicsCommand` | Immutable parsed control values for one APC command (action, format, dimensions, ids, placement geometry, quiet mode, etc.) |
| `GraphicsCommandParser` | Incremental parser for an APC `ESC _ G` string: control key/value parsing, streaming base64 decode, chunk bookkeeping and bounds checks. Runs on the PTY reader thread and never holds a whole base64 payload as one string |
| `GraphicsImageLoader` | Bounded zlib decompression, PNG validation/decoding and raw RGB/RGBA conversion. Produces a decoded `BufferedImage` and its dimensions; runs off the EDT |
| `GraphicImage` | Decoded pixels, dimensions, id, approximate byte cost, usage/transient flag and last-used time |
| `GraphicPlacement` | Picture reference, anchor (`TextLine` + column), source rectangle, cell offsets, destination size, z-index and placement id |
| `GraphicsStore` | Per-terminal image map, placement list, id allocation, replacement, delete selectors, quota/LRU eviction and query responses |
| `GraphicsAction` | A `TerminalAction` that applies a completed command to `TerminalModel` on the EDT and sends any protocol response |

Existing files to change:

- `TerminalControl`: recognise APC, feed `GraphicsCommandParser`, queue `GraphicsAction`, reset incomplete loads, suppress graphics payloads from the activity log, update pixel-size reporting.
- `TerminalModel`: own the `GraphicsStore`; add placement API and lifecycle hooks; expose placements and anchor resolution to the view.
- `TerminalView`: paint placements in the correct z-order; provide exact cell/content pixel geometry; repaint when graphics change.
- `JTerminalPane`: send exact cell-grid pixel dimensions to the PTY; update them on font changes.
- `CSIEscapeAction`: add `CSI 14t`/`16t`/`18t` size reports used by graphics clients.
- `TerminalPreferences`: add an enable/disable preference (default enabled) if desired.
- `TerminalLogWriter`/`TerminalControl` logging path: replace APC image payloads with a short placeholder in logs.

### 3.3 Parsing and threading

APC sequences need streaming support; the existing escape parser's whole-sequence `StringBuilder` is not suitable for multi-megabyte image uploads.

Proposed flow:

1. In `TerminalControl.processChar`, recognise `ESC _` (APC introducer). Flush the pending text line as usual. While inside an APC, consume characters until the ST terminator `ESC \`. Generalise the existing OSC "awaiting ST" handling so both OSC and APC recognise `ESC \`; an interrupted or malformed APC is discarded safely. The characters are ASCII control data and base64, so the existing UTF-8 character stream is sufficient.
2. `GraphicsCommandParser` accumulates the control portion until the first `;`, then feeds payload characters through a streaming base64 decoder. It must accept both:
   - a base64 stream split across chunks at arbitrary boundaries, and
   - clients such as Chafa that base64-encode each chunk independently with padding.
   Carry the partial base64 quartet between chunks and ignore padding once the final chunk is reached.
3. On the first chunk (`m=1` or final), parse and validate the control keys. Remember the initial command's metadata and quiet setting for continuation chunks. Continuation chunks normally contain only `m` and payload. Cap:
   - a single component's payload and the total in-progress upload,
   - decoded image dimensions to 10,000 × 10,000,
   - decoded image bytes to the image quota.
   Reject an oversized or malformed upload with an error response (if an id was supplied and quiet mode allows it) and abandon the in-progress load.
4. When the final chunk arrives, decompress zlib if `o=z`, decode PNG or validate raw RGB/RGBA length, convert to a decoded image, and create a `GraphicsAction`. This work happens on the reader thread (or a small dedicated worker if profiling shows it necessary), not on the EDT, so a large image does not freeze the Swing UI. Parsing blocks the PTY reader while decoding, which naturally provides backpressure and preserves stream order relative to subsequent text.
5. `GraphicsAction` runs on the EDT in the same FIFO queue as text/CSI actions. It updates `GraphicsStore`/`TerminalModel`, sends any response through `TerminalControl.sendUtf8String`, and asks the view to repaint. Because the response is queued from the same ordered action stream as `CSI c` device-attribute replies, a query response arrives before the following DA reply as the protocol requires.

Text and graphics commands interleave in stream order. For example, a transmit-and-display command followed by text should both place the image and advance the cursor before the text is laid out.

#### Responses

Responses are written as `ESC _ G <keys> ; <message> ESC \`, with:

- `i=<image id>` echoed when supplied; for `I=` image-number allocation include the allocated `i` and original `I`
- `p=<placement id>` echoed when supplied and relevant
- `OK` on success, or an error string beginning with a standard code such as `EINVAL:`, `ENOENT:`, `ENOSPC:`, `EPERM:` followed by a short printable explanation
- respect `q`: `q=0` sends both OK and errors, `q=1` suppresses OK, `q=2` suppresses both
- do not send unsolicited responses for anonymous images or commands without an identifier that the specification says should remain silent

For detection, `a=q` must return `OK` for a valid direct RGB/RGBA/PNG payload without storing it; unsupported transport media/formats return an error. This is what lets clients distinguish "supported" from "not supported" rather than waiting for a timeout.

### 3.4 Supported commands and keys

| Area | Supported in v1 | Behaviour when unsupported |
| --- | --- | --- |
| Actions | `t` transmit, `T` transmit+display, `p` place, `d` delete, `q` query | `f`, `a`, `c`, `r` return an error/are ignored safely; the protocol state is unchanged |
| Media | `t=d` only | `f/F/t/T/s/S` fail/query as unsupported; clients fall back to direct |
| Formats | `f=32` RGBA (default), `f=24` RGB, `f=100` PNG | `f=8/16` and unknown formats fail with `EINVAL` |
| Compression | `o=z` zlib, bounded decompression | `o=s/p` (Zstandard) fails; clients fall back to zlib/none |
| Chunking | `m=0/1`, one active load per terminal | malformed/oversized transfer is aborted |
| IDs | `i` image id, `p` placement id, `I` image number allocation | both `i` and `I` in one command is `EINVAL` |
| Placement | `x,y,w,h` source rect; `X,Y` cell offsets; `c,r` cells; `C` cursor policy; `z` z-index; `k=0/2` sampling | `U=1` and relative `P/Q/H/V` fail as unsupported; `k=1` treated as linear |
| Deletion | all non-animation delete selectors: `a/A`, `i/I`, `n/N`, `c/C`, `p/P`, `q/Q`, `r/R`, `x/X`, `y/Y`, `z/Z` | animation frame delete `f/F` is a harmless no-op/unsupported response |

Rules worth writing down explicitly:

- Retransmitting an image with an existing non-zero `i` deletes the old image and all of its placements before storing the new data, as the specification requires.
- A non-zero placement id identifies a placement uniquely within its image and replaces an existing placement with the same `(i,p)`. A `p=0` placement adds a new placement; multiple anonymous placements are allowed. Placement ids are ignored for `i=0`.
- Lowercase delete selectors remove placements but preserve image data for later redisplay. Uppercase selectors also free the image data when it has no remaining placements. Anonymous images with no remaining placements are freed automatically.
- On transmit-only (`a=t`) without an explicit id, use an internal id and do not send a response; keep it only while reachable or until storage pressure.
- Cursor movement after placement: move right by the cell footprint and down by the cell footprint, unless `C=1`; clamp/settle the cursor using the same rules as other cursor movement, and let the model scroll if the placement extends below the display. `C=1` leaves the cursor exactly where it was.

### 3.5 Storing images and anchoring placements in the text model

The key simplification is to anchor each placement to the existing `TextLine` object rather than to absolute screen coordinates.

- `TerminalModel` already moves `TextLine` objects when scrolling, inserting/deleting lines, saving the alternate screen and switching back. A placement anchored to `(TextLine, column)` therefore scrolls with its text automatically and into the scrollback like any other row.
- `GraphicsStore` holds decoded `GraphicImage`s by id and a list of `GraphicPlacement`s. Each placement records its anchor `TextLine` and starting column, not a mutable line index.
- To resolve anchors for painting, the model keeps an `IdentityHashMap<TextLine, Integer>` mapping active lines to their current indices, rebuilt lazily after structural changes only when placements exist. A placement whose anchor is not in the active line list (for example, it belongs to the inactive alternate buffer, or was trimmed from scrollback) is not drawn. `GraphicsStore.prune` removes placements whose anchors have been dropped permanently.
- Give `TextLine` no graphics fields if that keeps the text model simpler; the store's placement list is small and the identity map is only needed when graphics are present. If profiling shows many placements, an anchor id field on `TextLine` is an easy later optimisation.
- Use `GraphicsStore.clearScreen()` on full-screen erase (`CSI 2J`/`3J`), `clear()` on full reset, and `useAlternateBuffer`/`clearScrollBuffer` lifecycle hooks to implement the protocol's clearing rules. Ordinary erase-character/line operations do not delete graphics.

This mirrors Ghostty's pin model and WezTerm's cell attachment without introducing a new row abstraction into Terminator's model.

### 3.6 Rendering

`TerminalView` already paints with Java2D, so rendering a decoded `BufferedImage` is straightforward.

For each visible region:

1. Compute the destination pixel rectangle from the anchor line's current screen position, the anchor column, the cell size and the placement's `X`/`Y` offsets. The existing insets and `modelToView` coordinate conventions apply directly.
2. Compute the destination size:
   - both `c` and `r`: `c * cellWidth` by `r * cellHeight` (stretch to that cell rectangle),
   - only one: preserve the source aspect ratio using the current cell size,
   - neither: use the source rectangle's pixel size, interpreted in Swing pixel coordinates.
   Clip the source rectangle to the decoded image, and clip drawing to the view's clip bounds.
3. Split placements into two passes:
   - negative z-index: draw after the background fill and before text, so text sits on top of the image,
   - zero/positive z-index: draw after text (and selection), so the image sits on top of text.
   Sort each pass by `(z, image id, placement id)` so overlapping/alpha-blended placements are deterministic. The cursor remains the topmost element.
4. Draw with `Graphics2D.drawImage(image, dx, dy, dx2, dy2, sx, sy, sx2, sy2, null)`. Use bilinear interpolation for normal sampling and nearest-neighbour for `k=2`. Alpha blending is handled by Java2D.
5. Keep a small scaled-image cache in `TerminalView` only if profiling shows Java2D rescaling is expensive. Cache entries must be bounded, keyed by image/source/destination size, and invalidated on font/scale changes or image deletion.

`model.graphicsChanged()` should invalidate the view and repaint. Most graphics commands are rare compared with text output, so repainting the view (or the affected placement bounds) is acceptable initially.

#### Resizing, font changes and scrolling

- Because placements anchor to `TextLine`s, line scrolling and scrollback have correct movement for free.
- Terminator does not re-wrap lines at the terminal width, so the Kitty specification's line-rewrapping placement rules do not need to be implemented. Keep the column anchor on the same line and clip to the new width.
- Store the cell size at placement creation for aspect ratio calculations where the specification requires stable geometry across font changes. On cell-size change, placements with explicit `c/r` keep their cell footprint; other placements scale consistently with the cell size and preserve aspect ratio. Recompute from stored source dimensions rather than repeatedly rescaling an already scaled bitmap so rounding does not accumulate.
- When the alternate screen is entered, its fresh `TextLine`s start without placements; the main screen's placements stay attached to the saved main-screen lines and reappear when the main screen returns. Clear the alternate screen's placements on leaving/entering as specified. A full reset clears all images, placements and in-progress uploads.

### 3.7 Exact terminal geometry

Graphics clients rely on the cell size in pixels. Terminator currently sends `view.getVisibleSize()` as `ws_xpixel`/`ws_ypixel`, which includes the view border and may not be `cols * cellWidth` by `rows * cellHeight`. Before or alongside graphics, change the size notification to report the exact content grid size:

- `contentPixelWidth = cols * charUnit.width`
- `contentPixelHeight = rows * charUnit.height`

and ensure it is updated whenever the font changes (not only when the component is resized).

Also implement the standard text-area size queries in `CSIEscapeAction`:

- `CSI 14 t` → `CSI 4 ; height ; width t` (text area pixels)
- `CSI 16 t` → `CSI 6 ; height ; width t` (cell pixels)
- `CSI 18 t` → `CSI 8 ; rows ; cols t` (text area cells)

These are useful to clients that use CSI size queries instead of `TIOCGWINSZ`, and they make the cell geometry unambiguous. No new terminfo capability is required for the Kitty protocol; applications detect it through the `a=q` query.

### 3.8 Memory limits, safety and logging

Terminal output is untrusted input. The implementation must fail closed rather than allocate or decode arbitrarily:

- Maximum image dimension 10,000 × 10,000 (matching Kitty and Ghostty), and reject any image whose decoded RGBA byte size exceeds the quota.
- Per-terminal image storage quota. Suggest **64 MB** initially, with LRU eviction of unplaced/oldest images; make it a constant and consider a preference later. Kitty/Ghostty use 320 MB per buffer, but Terminator can have many panes in one JVM heap, so 64 MB is a safer default while still holding several 1080p images. `Terminator.checkMemory()` can also ask stores to drop unreferenced/scaled caches under memory pressure.
- Cap both in-progress encoded/base64 data and decoded data against the same accounting. Only one chunked upload per terminal is allowed; a new non-transmission command, a delete, or reset aborts it.
- Before decoding PNG, read and validate the PNG signature/IHDR dimensions using a bounded stream, then decode with ImageIO. Close image streams in `finally`; catch all codec errors and return `EINVAL` without crashing or logging stack traces per byte.
- Do not read files or shared memory objects. This avoids path traversal, symlink, special-file and cross-process information-leak issues entirely, and matches Ghostty's direct-only core default.
- Bounds-check `x/y/w/h`, source rectangles, cell counts and arithmetic using `long` before converting to `int`; reject absurd offsets and zero/negative dimensions.
- Suppress image payloads from `TerminalLogWriter`. The log is enabled by default; logging multi-megabyte base64 chunks would bloat logs and leak image contents. Keep a short marker such as `[graphics: image id 12, 4096 bytes]` or omit the APC entirely, while still logging ordinary terminal output.
- Response strings must contain only printable ASCII and never include data derived from unsupported filesystem paths (there are none in v1).
- Add an enable preference (default true). When disabled, discard graphics APCs without storing data and do not answer `a=q`, so clients naturally fall back to text; this matches Ghostty's behaviour when storage is disabled.

### 3.9 Interaction with existing features

- **Copy/paste and selection:** images are not part of the text buffer and do not change copied text. Selection highlighting still paints over text; positive-z images are drawn above text, so consider whether selection should remain visible above images (recommended: draw selection tint after positive-z images, or keep the cursor and selection above images).
- **LLM snapshot:** snapshot code reads `TextLine` text only; images are ignored, which is acceptable.
- **Scrollback flushing/memory pressure:** when scrollback lines are discarded, placements anchored on those lines are pruned. Uppercase image deletion frees data immediately; LRU eviction removes placements that reference evicted images.
- **Activity logs/screenshots:** no change to terminal logs beyond redaction of APC payloads. If screenshot support is added later, it can reuse decoded images.
- **Multiple panes:** each `TerminalModel` has its own `GraphicsStore`; quotas are per terminal in v1, with an optional global trim hook later.

## 4. Deliberately deferred features

Keeping these out is a scoping decision, not an inability to add them later:

1. **Unicode placeholders / virtual placements (`U=1`)** — high value for embedding images inside text TUIs and tmux, but requires intercepting `U+10EEEE`, combining diacritics, foreground/underline colour encoding, and mapping placeholder cells through Terminator's `String`-based `TextLine` model. This is a substantial, separate feature and should come after direct placements work.
2. **File/temporary/shared-memory transmission** — considerable security and platform work (regular-file checks, temp-directory restrictions, SHM cleanup, verified tokens) for little utility on local terminals. Direct chunking works over SSH and is what clients fall back to.
3. **Animations** — timers, frame composition, storage/eviction, and repaint scheduling. Most terminal image-preview use is static.
4. **Relative placements (`P/Q/H/V`) and read action `a=r`** — only useful once placeholders/animations exist; `a=r` should return `EPERM` for security.
5. **Indexed colour formats, Zstandard, feature-query negotiation** — new/low-usage features. Returning normal query responses without advertising them lets clients fall back.
6. **Sixel** — can be added later as a separate parser and renderer if legacy viewer compatibility becomes important. It shares the decoded-image store and placement layer but not the Kitty command parser.
7. **iTerm2 inline images** — low value on Terminator's supported platforms compared with Kitty protocol; not part of this proposal.

## 5. Implementation plan

### Phase 1 — protocol parser and data path

- Add APC recognition/ST handling to `TerminalControl`/`EscapeParser` without changing existing CSI/OSC behaviour.
- Implement `GraphicsCommandParser` with streaming base64, chunk assembly, key/value validation and limits.
- Implement image decoding: raw RGB/RGBA, PNG (with dimension pre-check), bounded zlib.
- Implement `GraphicsStore` images/placements, IDs, replacement, delete selectors and quota.
- Add query handling and responses; add log redaction.
- Unit tests for parser/chunking/formats/limits/quota/query.

### Phase 2 — model and rendering

- Add placement anchoring to `TextLine` identity and model lifecycle hooks.
- Add `TerminalView` rendering passes, geometry, scaling and cursor movement.
- Implement clear screen/reset/alternate-screen/scrollback interactions.
- Fix pixel size reporting and add CSI 14/16/18 `t` responses.
- Add preference toggle and repaint invalidation.
- Unit tests for placement replacement/deletion/cursor movement/anchoring; manual checks with `icat`, `chafa -f kitty` and a small raw-protocol script.

### Phase 3 — polish after validation

- Feature-query (`e=`) responses for supported actions if clients need explicit capability negotiation.
- Scaled-image cache if profiling demonstrates a need.
- Documentation for users and a `doc/` section describing supported protocol subset and security/limits.
- Consider Unicode placeholders and Sixel separately based on user demand.

## 6. Testing and acceptance criteria

Automated tests (using the project's `@Test`/`Assert` style, no new dependency):

- command parser: key/value parsing, unknown keys ignored, signed z-index, limits, invalid values
- base64: split at non-4-character boundaries, padded per-chunk input, unpadded input, malformed input
- chunks: continuation metadata, missing final chunk, abort on delete/reset, oversized upload
- formats: RGB/RGBA length validation, PNG dimension/signature checks, zlib success/overflow, corrupt data
- store: id allocation, `i`+`I` rejection, replacement deleting old placements, placement id replacement, all delete selectors, lowercase vs uppercase data freeing, quota eviction
- rendering geometry: anchor resolution after scroll/insert/delete/alternate-screen switch, source rect clipping, cell scaling, cursor movement and `C=1`
- responses: quiet modes, id echoing, query before device attributes ordering
- log redaction: no base64 payload reaches `TerminalLogWriter`

Manual acceptance:

- `kitten icat image.png` displays the image, scrolls correctly and disappears on clear/full reset.
- `kitten icat photo.jpg` works through direct zlib-compressed RGBA.
- `chafa -f kitty image.png` displays and deletes/replaces correctly.
- Images placed in the main screen survive alternate-screen applications and return when the child exits.
- Text can be drawn above negative-z images; positive-z images cover text; cursor remains visible.
- Font resize and terminal resize keep placement anchored to the right cell and scale sensibly.
- A scripted malformed/oversized upload cannot crash Terminator, freeze the EDT, or consume unbounded memory.
- Clients that query support see `OK` before the `CSI c` response, and clients that try file/SHM/Zstandard see errors and fall back to direct transmission.

## 7. Open choices to settle before implementation

- **Quota constant:** 64 MB per terminal is the recommendation; if users routinely display 4K/8K images, make it a preference rather than increasing the hard-coded value.
- **Selection paint order:** keep selection/cursor above images; this is a small rendering decision that should be explicit in code.
- **Feature queries:** base query support is required; `e=` feature queries are a small follow-up and should not delay v1.
- **Unicode placeholders:** useful but defer until direct placement, scrolling and rendering are solid; doing it earlier would put the hardest text-model interaction on the critical path.

## References

- Kitty graphics protocol specification: <https://sw.kovidgoyal.net/kitty/graphics-protocol/> (source: `docs/graphics-protocol.rst` in `kovidgoyal/kitty`)
- Kitty reference implementation: `kitty/graphics.c`, `kitty/graphics.h`
- Ghostty graphics implementation: `src/terminal/kitty/graphics*.zig` (`graphics_command.zig`, `graphics_image.zig`, `graphics_storage.zig`, `graphics_exec.zig`, `graphics_render.zig`, `graphics_unicode.zig`) in `ghostty-org/ghostty`
- WezTerm Kitty implementation: `term/src/terminalstate/kitty.rs`, `term/src/terminalstate/image.rs`, `term/src/terminalstate/sixel.rs`, `wezterm-cell/src/image.rs`
- Kitty `icat` client: `kittens/icat/` (`detect.go`, `process_images.go`, `transmit.go`)
- Chafa Kitty renderer and terminal database: `chafa/internal/chafa-kitty-renderer.c`, `chafa/chafa-term-db.c`
