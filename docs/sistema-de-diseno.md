# Pro Developer Studio — CodeBench Desktop

## Direction & Feel
Deep-black Darcula IDE engineered for prolonged Java coding sessions. Aesthetic sits at the intersection of **Modern Desktop Native** and **Technical Precision Minimalism**. Near-black canvases let syntax highlighting and editor data command primary focus while reducing eye strain in low-light environments.

## Depth Strategy
**Borders-only** (hairline 1px `#2E3034`). No drop shadows on panels; surface tonal shifts create hierarchy. Floating overlays (tooltips, popups) may add subtle shadows.

## Surface Hierarchy
| Token | Hex | Role |
|---|---|---|
| BACKGROUND | `#111214` | Root frame, rail, header, status bar |
| SURFACE | `#1B1D21` | Editor canvas, side panels, tab bars, text areas |
| SURFACE_HIGH | `#252729` | Elevated cards, active toolbars, popovers |
| SURFACE_HOVER | `#2D2F33` | Hover state on surfaces |
| SURFACE_PRESSED | `#383B40` | Pressed state on surfaces |
| GHOST_HOVER | `#1F2123` | Subtle hover on dark surfaces (rail buttons) |
| DISABLED_FILL | `#161719` | Disabled elements |
| OUTLINE | `#2E3034` | Hairline 1px dividers |

## Text Hierarchy
| Token | Hex | Role |
|---|---|---|
| TEXT | `#A9B7C6` | Primary text (Darcula standard) |
| TEXT_MUTED | `#808080` | Secondary labels, descriptions |
| DISABLED_TEXT | `#505356` | Disabled controls, placeholders |

## Accent & Semantic
| Token | Hex | Role |
|---|---|---|
| ACCENT | `#4A88C7` | Active selection, focus ring, caret |
| ACCENT_FILL | `#3D6DA4` | Primary button fill |
| ACCENT_HOVER | `#4479B4` | Primary button hover |
| ACCENT_PRESSED | `#335D8C` | Primary button pressed |
| ACCENT_TEXT | `#6897BB` | Light accent for text on dark surfaces |
| ON_ACCENT | `#FFFFFF` | Text on accent-filled buttons |
| SUCCESS | `#499C54` | Passing tests, valid states |
| WARNING | `#BE9117` | Linter cautions, breakpoint pauses |
| ERROR | `#FF6B68` | Compilation failures, runtime exceptions |
| ERROR_TEXT | `#FF6B68` | Error text on dark surfaces |
| SUCCESS_FILL | `#14241A` | Banner fill when all cases pass |
| ERROR_FILL | `#281416` | Banner fill when a case fails |
| SELECTION | `#214283` | Editor selection highlight |

## Typography
- **UI chrome**: Inter (Regular 400, Bold 700 for brand)
- **Code & data**: JetBrains Mono (Regular 400, Medium 500)
- Sizes: 11px header labels, 12px secondary, 13px body, 14px brand / 15px values
- Monospace font renders all code, line numbers, terminal output, and metric values

## Spacing
- Base unit: 4px
- Dense 4px grid for tree rows and editor lines (24-28px row height)
- Component padding: 4-10px
- Section gaps: 8px

## Syntax Highlighting
| Token | Hex | Targets |
|---|---|---|
| Keywords | `#5E95D8` | import, class, public, return, if, for |
| Types | `#C7AD5E` | Class names (Solution, Arrays) |
| Strings | `#64B57B` | String literals, char literals |
| Numbers | `#C7AD5E` | Numeric literals |
| Comments | `#686F80` | Line and block comments (italic) |
| Annotations | `#AA92C4` | @Override, @Test |
| Base text | `#A9B7C6` | Identifiers, operators |

## Notes Palette
Colors for note content only (editor and preview), defined in `NotesPalette`. The rest of the window keeps the tokens above. `DARK` is the default; `LIGHT` is the light background option. Both instances are immutable. In the DARK column, a token that reuses a `Theme` constant shows it in parentheses.

| Token | DARK | LIGHT | Role |
|---|---|---|---|
| BG | `#1B1D21` (SURFACE) | `#FFFFFF` | Note canvas |
| TEXT | `#A9B7C6` (TEXT) | `#24292F` | Reading text |
| HEADING | `#D5DCE4` | `#111214` | Headings and bold |
| MUTED | `#8C939C` | `#57606A` | Quotes, strikethrough, hints |
| LINK | `#6897BB` (ACCENT_TEXT) | `#2F5F94` | Links |
| CODE_BG | `#252729` (SURFACE_HIGH) | `#F1F3F5` | Inline and block code |
| SELECTION | `#214283` (SELECTION) | `#CFE3FA` | Text selection |
| CARET | `#4A88C7` (ACCENT) | `#3D6DA4` | Caret, list and task markers |
| RULE | `#2E3034` (OUTLINE) | `#D8DCE1` | Separators and table borders |
| ERROR | `#FF6B68` (ERROR_TEXT) | `#CF222E` | Error hint in the empty editor |

Reading text reaches at least 4.5:1 on the background where it is drawn. Do not use TEXT_MUTED (`#808080`) for reading text in the preview: on SURFACE it reaches only 4.3:1.

## Key Component Patterns
- **ActionButton PRIMARY**: 28px h, 4-10px pad, 4px radius, bg ACCENT_FILL, text ON_ACCENT
- **ActionButton GHOST**: transparent bg, text TEXT_MUTED, hover bg GHOST_HOVER
- **ToggleChip**: 2px accent underline when selected, text TEXT when active / TEXT_MUTED when inactive / DISABLED_TEXT when disabled
- **Options button (⋯)**: 26×24px, three painted dots (TEXT_MUTED; TEXT on hover, pressed or open), hover fill SURFACE_HOVER, pressed fill SURFACE_PRESSED, FocusRing on keyboard focus. Its JPopupMenu sets its own colours (SURFACE_HIGH background, TEXT text); Theme.install() does not change for it
- **Font submenus («Letra del editor», «Letra de la vista»)**: JMenu with JRadioButtonMenuItem per installed font (Theme.isInstalled), each drawn in its own family; selection uses the menu's own UI (Theme.SELECTION / TEXT), not Metal's. Keyboard: Enter on the submenu highlights the active letter; Escape closes the whole menu
- **Note tabs**: one per document; text TEXT_MUTED (TEXT when active or hovered); 2px ACCENT underline on the active tab. Tabs of `notes/` get a × close control (22×25px hit area, 16px glyph), focusable with Tab and activated with Enter or Space; `notes.md` has none. Tabs that do not fit scroll horizontally, and the scrollbar appears only when needed.
- **Card**: flat SURFACE fill, no border radius (Swing limitation), uppercase header label in UI_HEADER
- **Input fields**: bg BACKGROUND (inset look), 1px OUTLINE border, 4-8px padding
- **ComboBox**: 4px radius, OUTLINE border, chevron arrow
- **WindowControls**: Windows-style rectangular buttons (46×30px), glyph #A9B7C6, close hover bg #C42B1C with white glyph, others hover bg #2D2F33. Order: minimize ─, maximize □, close X. Positioned at top-right of title bar.
- **MetricsTile**: SURFACE bg, UI_HEADER label + MONO value, 1px grid gap
- **RunIndicator**: spinner + step + elapsed time while running; state icon + result when it ends. One per output panel
- **StateIcon**: painted check, cross, warning, dot and spinner. Never use font glyphs for state: the bundled fonts lack them
- **ConsoleView**: INFO muted, stdout TEXT, errors ERROR_TEXT, warnings WARNING. `File.java:6` is a link. Output is batched, keeps the last 2000 lines, and follows the end only if the user is already there
- **Toast**: bottom right, one at a time, optional action (Deshacer). For results that need no decision
- **Prompt**: text input and confirmations. Validates while typing; destructive confirmations focus Cancelar
- **ChoiceList**: two-line rows with hover, SELECTION fill and an empty state; used by sessions, projects and versions
- **SideRail / RailButton**: 32px buttons, 2px accent bar when active
- **Scrollbar**: THUMB `#2A2D35`, THUMB_HOVER `#383C46`, round 8px, no arrows

## Chrome rules (UI/UX tasks 2026-12)
Each piece of information is shown once; every function that is hidden stays reachable.
- **Panel headers**: no label row above a panel whose name the rail tooltip already gives (the Explorer shows its project as the tree root). A panel adds a row only when it holds controls
- **OnliCode initial state**: Explorer and Editor only. `PanelDock` owns the three splits, builds Notes on first show, applies a toggle in one layout pass and remembers divider positions. Visibility is saved per project (`OnliCodeState.PanelPrefs`)
- **Panel shortcuts**: Ctrl+B Explorer, Ctrl+J Console, Ctrl+Shift+N Notes (`PanelShortcuts`, window-wide). Rail tooltips end with the key. No panel component may bind these keys
- **Save state**: `SaveIndicator`. The dirty dot says "unsaved"; "Guardado" lasts 2 s and goes silent; "Error al guardar" stays until resolved
- **Notes header**: one row. Tabs fill it; the mode chips and ⋯ sit on the right and never shrink (the tabs scroll instead). The formatting bar is optional: hidden the first time a project opens, toggled in ⋯, remembered per project. Notes owns 2 rows, 3 with the bar
- **Explorer filter**: `*.class`, `*.pyc` and `__pycache__` are hidden in the tree only (`GeneratedFiles`), never on disk; the context menu's "Mostrar archivos generados" toggles them per project. Deleting a folder says how many hidden files go with it
- **One result (Leet)**: `RunOutcome` decides the split. The full summary lives only in the result banner; the run indicator shows icon plus a short state (Aprobado, Falló, Compilando, Detenido); the bottom status bar returns to "Listo" and carries session messages only (saved, JDK, language)
- **Leet Problem panel**: one row of tabs (Enunciado, Restricciones, Notas, Firma) with 6px horizontal padding and scroll layout as a safety net. Preview is a toggle inside each text, not a tab
- **Editor footer (Leet)**: `EditorFooter` shows compile state, the first-error button and "Ln, Col". Constants the user cannot change (indent, encoding, line ending) are not shown
- **Drag**: dividers next to the editor (Explorer | editor, Problem | editor) drag an outline and reflow the text once on release; the vertical dividers stay continuous

## Interaction
- Every control has hover, pressed, focused (1px ACCENT ring, keyboard focus) and disabled states. Hover fades are short (`Fade`)
- The run button becomes Detener in place, with reserved width, so nothing shifts. A double click never starts and stops a run
- Actions that cannot run are disabled, not hidden
- Processes, disk scans and SQLite never run on the EDT. Update only the row, line or run of text that changed; no blanket `repaint()`
- Toolbars center their groups with `Dialogs.centered`; FlowLayout alone sticks them to the top
