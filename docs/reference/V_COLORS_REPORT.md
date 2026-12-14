# `V-Colors` (`ViLLaiN's Mirc Auto Color Addon`) — Complete Feature & Color Inventory

> **Source File:** `V-Colors` (`1,238` lines, Created March 2006 / Last Modified May 2021, Coder: ViLLaiN / saKib)
> **Purpose:** Complete catalog of every color preset, algorithmic text transformer, emotion shortcut, nick wrapper, and mSL function in `V-Colors` so you can select exactly what to port natively into **ViLLaiN Irc Android** (`:core:formatting` + Compose Settings/Chat).

---

## 1. High-Level Architecture & Core Pipeline

When the addon is enabled (`#spoinp.des on`), every outgoing non-command chat message (not starting with `/` or `!`, and not sent in `Status Window`) passes through a **3-stage pipeline**:

```mermaid
flowchart LR
    A["User Input (ON *:input:*)"] --> B["Stage 1: Nick Auto-Wrapper<br/>Detects channel nicks (op/voice/hop/regular)<br/>Wraps with %pref.ncol ... %suf.ncol"]
    B --> C["Stage 2: Emotion & Badword Expander<br/>alias emotion: expands 80 shortcuts<br/>+ optional db\\words.spo <bleep> filter"]
    C --> D["Stage 3: Color & Design Engine<br/>alias col: applies Normal, Static Frame,<br/>or Algorithmic Transform"]
    D --> E["say $col(%text, %t) + halt"]
```

---

## 2. Core Functional Modules (All 7 Feature Groups)

| # | Feature Module | Source Lines | What It Does | Android Port Readiness |
|---|---|---|---|---|
| **F1** | **Master Auto-Color Toggle & Input Interceptor** | `29–52` | Intercepts outgoing chat lines (skips `/` and `!` commands and Status Window) and routes them through nick-wrapping → emotion expansion → color formatting. | **High** — Hook directly into `ChatBufferStateHolder.sendUserInput()` before `IrcCommandBuilder.privMsg()`. |
| **F2** | **Channel Nick Auto-Wrapper** | `32–43`, `570–576`, `973–983` | Scans every word of an outgoing message; if a word matches a nick in the active channel (`isop`, `isvo`, `ishop`, or `ison`), wraps it with custom **Nick Prefix** (`%pref.ncol`) and **Nick Suffix** (`%suf.ncol`) (optionally including status prefix `.pnick` like `@`/`+`/`%`). | **High** — Already have live channel user sets & ranks in `IrcStateTracker`. |
| **F3** | **Normal Mode Color & Affix Builder** | `156–159`, `543–556`, `839–866`, `945–969` | Picks Foreground (`0–15`: White, Black, Darkblue, Darkgreen, Red, Brown, Purple, Orange, Yellow, Lightgreen, Seagreen, Skyblue, Blue, Pink, Darkgray, Gray) + Background (`0–15`), optional **Bold** (`\u0002`), optional **Underline** (`\u001F`), plus custom **Prefix** (`%pref.col`) and **Suffix** (`%suf.col`). | **High** — Extends existing `decorEnabled`/`decorBold`/`decorUnderline` in `AppPreferences`. |
| **F4** | **Static Decorative Frame Presets (130 Presets)** | `160–433` | Wraps message text inside symmetric ASCII/Unicode + mIRC `Ctrl+K` color borders across 8 named collections (see Section 3). | **High** — Pure Kotlin data table (`ColorPresetCatalog`). |
| **F5** | **Algorithmic Text Transformers (6 Engines)** | `435–454`, `1112–1181` | Per-character procedural formatters: `[B][L][O][C][K]`, `Random-Color` (6-color rainbow), `Ascii` (styled glyphs), `Confusion` (`sublin` mixed colors/case), `Black-White` (checkerboard), and `Matrix` (alternating crimson/dark-red). | **High** — Pure Kotlin string transformers (clean, fast, zero mSL overhead). |
| **F6** | **Emotion & BDCHAT Slang Expander (80 Shortcuts)** | `55–151` | Word-by-word token replacement expanding 80 classic English & Banglish/BDCHAT shortcuts (e.g., `wc`, `wb`, `ws`, `asw`, `lol`, `wow`, `joss`, `hhmg`, `khek`, `brb`, `omg`) into colored/stylized text, plus optional profanity `<bleep>` masking. | **High** — Pure Kotlin `Map<String, String>` with toggleable packs (Classic English vs. BDCHAT/Banglish). |
| **F7** | **Live Preview & "Test the Design" Sandbox** | `525–581`, `867–872`, `933–944` | Desktop script renders `.bmp` previews via `@dr.spocol`/`@dr.nickcol` hidden picture windows and has a `"Test the Design"` button that echoes locally (`echo -a`) without spamming the channel. | **High** — Native Compose live preview using existing `MircFormatter.format()` (zero bitmap hack needed!). |

---

## 3. Complete Color & Design Preset Catalog (`136` Branches in `alias col`)

### A. Base 16-Color Picker (`Normal` Tab — `alias spo.cols`, lines `945–962`)
| Code | Name | Code | Name | Code | Name | Code | Name |
|---:|---|---:|---|---:|---|---:|---|
| `00` | White | `04` | Red | `08` | Yellow | `12` | Blue |
| `01` | Black | `05` | Brown | `09` | Lightgreen | `13` | Pink |
| `02` | Darkblue | `06` | Purple | `10` | Seagreen | `14` | Darkgray |
| `03` | Darkgreen | `07` | Orange | `11` | Skyblue | `15` | Gray |

*(Note: Android's `MircPalettes` already supports all 99 extended mIRC colors + 6-digit Hex `0x04`, so we can offer the classic 16 plus optional extended palette!)*

---

### B. Static Decorative Frame Collections (`129` Presets + `1` Plain)

| Collection | Variable Prefix | Count | Dialog Names | Visual Style / Palette Characteristics | Wired in Desktop UI? |
|---|---|---:|---|---|---|
| **Plain / Normal** | `%col.norm` | 1 | *Normal Tab* | User-chosen FG/BG (`0–15`) + Bold/Underline + custom Prefix/Suffix | Yes (Tab 1) |
| **Star / Classic** | `%my.star.one`–`five` | 5 | `Color-1` … `Color-5` | Blue/red `|| ¯¯¯¯¯¯ ||` bars, dark black-fill (`1,1`) blocks with red (`4,1`) or white (`0,1`) text, cyan/teal `|:·:|` pipes | Yes |
| **CheaT (Wide/Padded)** | `%my.star.six`–`seven` | 2 | `CheaT-1`, `CheaT-2` | Heavy space-padded white/black frames (`00,00:):):)` and `_ _ ... _ _`) | Yes *(caution: wide padding)* |
| **KooLColorS** | `%KooLColorS.one`–`five` | 5 | `KooLColorS-1` … `5` | Black-fill (`1,1`) with cyan/teal `.:.` / `] , , [` / `¸·¸` ornaments; red, cyan, silver, or gray text | Yes |
| **Plain Passthrough** | `%my.one` | 1 | *(unwired)* | Returns `$emotion(%tx,%tok)` with bold toggle only | No |
| **Design 1–47** | `%col.one`–`nine`, `%col.10`–`47` | 47 | `Design-1` … `Design-47` | Broadest classic mIRC collection: dark/silver frames (`Design-1..9`), purple/pink (`10, 12`), red/black (`11, 14, 20, 22, 29, 41`), cyan/blue (`15, 19, 24–26, 31–33, 35–37, 42, 44–45`), green (`13, 16, 23, 28`), fire/gold (`21, 30, 34, 38, 40`), silver/grey (`17–18, 27, 39, 43, 46–47`) | Yes *(note: `col.13` missing `return` in source)* |
| **ColorZ 1–18** | `%ColorZ.1`–`18` | 18 | `ColorZ.1` … `ColorZ.18` | Black-fill bars with Cyrillic/Unicode flourishes (`ҳ̲Ҳ̳ҳ̲`, `ɲղɳ`, `æ`, `¦|`, `Æ`, `©`) in red, cyan, rainbow, emerald, and silver | Yes |
| **KooL 1–12** | `%KooL.1`–`12` | 12 | `KooL.1` … `KooL.12` | Clean chevron gradients (`««« ... »»»`) in blue (`1`), teal (`2`), purple (`3`), lime/red (`4–5`), crimson/fire (`6–9`), silver (`10`), green (`11`), gold (`12`) | Yes *(duplicated in listbox)* |
| **Signature / Saku 1–9** | `%saku.1`–`9` | 9 | `Candy_Shop`, `jol`, `Desperate`, `r0cks`, `Runjhun`, `Dark_UK`, `JunaiD_Scorpio`, `psyKo`, `` `ReBeL `` | Custom BDCHAT member signature styles: teal/orange (`Candy_Shop`), red-bg `·=»‡«=` (`jol`), magenta/red `Æ` (`Desperate`), cyan/purple `°}{°` (`Runjhun`), silver/black (`r0cks`, `JunaiD_Scorpio`, `` `ReBeL ``), minimal cyan/yellow `[ text ]` (`Dark_UK`), clean dots `• .. text .. •` (`psyKo`) | Yes *(note: `saku.9` missing from `desoff`)* |
| **AriF 1–47 & Sakib 48** | `%AriF.one`–`47`, `%Sakib.48` | 36 | *(defined in `col()`, NOT added to dialog list)* | Minimal yellow-on-black (`AriF.one`), green/gold/fire/blue chevrons, diagonal slash gradients (`\ \ \ ... / / /` in `AriF.10`, `11`, `44`, `45`), clean bracketed frames (`AriF.18`, `22–24`, `29`, `30`, `42`), and long black-fill bar (`Sakib.48`) | **No (hidden/unwired in original dialog)** |

---

### C. Algorithmic Text Transformers (`6` Procedural Engines)

| # | Name | Alias & Lines | Transformation Logic | Sample Output (`Hello`) |
|---|---|---|---|---|
| **T1** | **`[B][L][O][C][K]`** | `spoblock` (`1112–1121`) | Wraps every character in `[x]`, replaces spaces with NBSP (`\u00A0`), applies `%spo.nor` + Bold/Underline + Prefix/Suffix. | `[H][e][l][l][o]` |
| **T2** | **`Random-Color`** *(6-Color Cycle)* | `randcol` (`1122–1142`) | Cycles each character through 6 mIRC colors (`04` Red → `06` Purple → `07` Orange → `02` Darkblue → `12` Blue → `03` Darkgreen), skips if length > 232 chars. | `^K04H^K06e^K07l^K02l^K12o` |
| **T3** | **`Ascii`** | `ascii` (`1143–1152`) | Prepends `^K01|` and substitutes stylized characters (`a→^K12a`, `b→ß`, `d→Ð`, `e→^K01e`, `i→^K01i`, `o→^K02ð`, `p→þ`, `x→X`, `y→Y`). | `| H e l l ð` (colored) |
| **T4** | **`Confusion`** | `sublin` (`1153–1161`) | Maps every letter `a–z` and `?` to alternating colors (`3, 4, 6, 7, 12, 13, 15`), bold/underline/reverse mixes, and mixed upper/lower case (`? → ¿?`). | Mixed colorful/styled letters |
| **T5** | **`Black-White`** | `bw` (`1162–1171`) | Alternates every character between Gray-on-Black (`15,1`) and White-on-Black (`0,1`), wrapped in a sleek `_ ¯ x·· ... ··x ¯ _` frame. | Monochrome alternating bar |
| **T6** | **`Matrix`** *(Crimson/Maroon Alt)* | `matrix` (`1172–1181`) | Alternates every character between Red-on-White (`4,0`) and Maroon-on-White (`5,0`) inside the `_ ¯ x·· ... ··x ¯ _` frame. *(Can also offer a true Emerald/DarkGreen Matrix variant for dark OLED!)* | Alternating red/maroon bar |

---

## 4. Complete Emotion & Slang Shortcut Catalog (`80` Unique Triggers in `alias emotion`, lines `55–151`)

### Group 1 — Universal IRC Greetings & Reactions (`29` shortcuts)
| Trigger | Expansion (Plain Meaning) | Styled/Colored? |
|---|---|---|
| `wc` | `WelCome` | Bold/underline |
| `wb` | `WelCome Back` (x3) | Bold/underline |
| `asw` | `AsSalam Wa-AalikuM` | Bold/underline |
| `ws` | `Walaikum Salam` | Bold/underline |
| `bye` | `Bye Bye` | Bold |
| `thx` | `Thanks` | Bold/underline |
| `ty` | `ThanK YoU` | Bold/underline |
| `tc` | `TaKe CaRe` | Bold/underline |
| `brb` | `ßê Rïght ßåcK` | Red/gray colored |
| `bbs` | `_ Be baCk sooN _` *(Note: duplicate `bbs` on L83 is unreachable)* | Silver/white on black |
| `gtg` | `Got To Go` | Bold/underline |
| `np` | `No ProBlemosSs` | Red/gray |
| `ok` | `O K _ _` | White-on-black |
| `nm` | `noT muCh..` | Styled |
| `btw` | `BY THE WAY` | Alternating Red/White blocks |
| `asl` | `_ A s L _` | White-on-black |
| `ppl` | `Peoplezz` | Bold/underline |
| `wu` | `WasSuPpP` | Red/gray/white |
| `lol` | `_ LooOooL _` | Monochrome fade on black |
| `lmao` | `Laughing My ASs off` | Bold/underline |
| `rofl` | `Rolling On The Floor Laughing` | Bold/underline |
| `haha` | `Há HàHª...` | Red/maroon |
| `hehe` | `Hèè Hèèh...` | Lightgreen/darkgreen |
| `hoho` | `H ðð H ð h...` | White/gray |
| `wow` | `_ WooOooW _` | Monochrome fade on black |
| `hmm` | `Hmmmm [ M ] mmmmM` | Red/maroon/gray |
| `omg` | `_ Oh MY GoD _` | Monochrome fade on black |
| `wtf` | `_ whaT tHe FiSh _` | Monochrome fade on black |
| `a1` | `AsTa--La--VisTa` | Cyan/red/green |

### Group 2 — Classic Emoticons & Symbols (`5` shortcuts)
| Trigger | Expansion |
|---|---|
| `:p` | `:þ` |
| `:D` | `:-D` |
| `??` | `¿ ? ¿ ? ¿` |
| `lala` | `laº¤°´ lẤ°´ láº¤°´ ...` |
| `k0` | `[[ :):):)... ]]` *(long smiley bar)* |

### Group 3 — Classic BDCHAT / Banglish Fun & Adda Macros (`46` shortcuts)
- **Laughs & Exclamations:** `hhmg` (*Hashte Hashte Moira Gelam*), `hhkl` (*Hasthe Hasthe Khida Lagse*), `hhgg` (*Hasthe Hasthe Gora Gori*), `hhbb` (*Hasthe Hasthe Bogol Bajai*), `hh` (*Jore joRe haIssHa lOi*), `khek`, `khik`, `khil`, `ole` (*Olë Olë...*), `oii`, `eii`, `joss` (`[[ \m/ JoSsS \m/ ]]`), `omk` (*O MoR KhoDa*), `ug` (*UiRaaa Gelammm reeee*), `dd` (*Distingggg...*), `jb` (*Jibon Bedonamoy*), `anr` (*Aay nare kAche aAynArE*), `n1` (*naI nAi Nai.. koNo shAnti naI*), `ann` (*aMi naIii nAiIiIi Naiiii..*), `j1` (*U know soMthinG?? cuRiosiTy is baD for HeaLtH..*).
- **Playful BDCHAT Banter / Roast Macros:** `jharii`, `noli`, `bati`, `tokta`, `latthii`, `usthaa`, `dgm`, `bkld`, `dinb`, `tmg`, `dupt`, `jutaa`, `ghat`, `edt`, `obtk`, `hgvb`, `dkhn`, `bbk`, `chorbi`, `gkh`, `kdub`, `aaj`, `ks`, `mn`, `kj`, `geli`.

*(Bonus in `emotion` L140–143: optional local profanity self-censor reading `db\words.spo` → replaces matched words with `<bleep>`.)*

---

## 5. Complete List of All `26` Aliases, Events & Dialogs

### Events & Groups
1. `#spoinp.des` (`ON *:input:*`) — Outgoing message interceptor + nick auto-wrapper + `$col(...)` dispatch.
2. `#tempocol` — Wraps `alias emotion` and `alias col`.
3. `menu channel,menubar` — Adds `☻ ViLLain Color Snippet` → Open/Close dialog toggle.
4. `on *:load` — Checks mIRC base dir (`chk.basedir`) & version `>= 6.12`, initializes defaults, runs `adv` banner.
5. `on *:unload` — Cleans up `%col*`, `%spocol*`, `%nickcol*`, `%ColorZ*`, `%KooL*`, etc.
6. `dialog spocol` (`init`, `sclick`, `edit`) — 4-tab configuration UI: **Normal**, **Design**, **Nick-Color**, **Extra** + global **On/Off** radios + **Test the Design** + **Credits**.
7. `dialog col.cred` — Credits popup reading `[credit]` INI metadata.

### All 26 Aliases
| Category | Aliases |
|---|---|
| **Core Formatting Engine** | `col`, `emotion`, `spoblock`, `randcol`, `ascii`, `sublin`, `bw`, `matrix` |
| **State & Design Switching** | `spocol`, `setdes`, `desoff`, `normcol`, `normcol2`, `nickcol`, `spo.cols` |
| **Desktop Bitmap Preview (Windows-only)** | `dr.spocol`, `dr.nickcol` *(replaced by native Compose `MircFormatter.format()` on Android)* |
| **UI Helpers & Guards (Windows-only)** | `adv`, `chknf`, `errnocol`, `warn.no.col`, `col.nfo`, `col.cred`, `chk.basedir`, `copyname`, `copymail` |

---

## 6. Legacy Bugs Spotted in Original `V-Colors` (To Fix During Android Port)

1. **Duplicate `bbs` shortcut** (lines `74` & `83`): Line 83 is never reached.
2. **Missing `return` in `col.13`** (line `234`): Evaluates string as a command instead of returning it.
3. **`[B][L][O][C][K]` selection mismatch** (lines `621` vs `792`): Listbox adds `[B][L][O][C][K]`, but `sclick` checks `4B 12L 4O 12C 4K`, so clicking it in the original dialog does nothing.
4. **36 Hidden Presets (`AriF.one`–`47` & `Sakib.48`)**: Defined in `col()` (lines `344–433`) but never added to the dialog list or `desoff`.
5. **Broken `pook` anti-tamper checks** (lines `584, 585, 598`): Calls non-existent `autocor.out` because the title/copyright was renamed from `Spook` to `saKib`.
6. **Duplicate listbox entries**: `KooL.1`–`KooL.12` are added twice (lines `618` and `623`); `Design-26`/`27` checked twice (lines `729–732`); `saku.9` omitted from `desoff`.
7. **Wide-padding spam risk**: `CheaT-1`, `CheaT-2`, `ColorZ.2`, `Sakib.48`, and `k0` emit 150–300+ spaces/smileys, which can trigger IRC flood/line-length truncation (512-byte RFC limit) on modern servers.

---

## 7. Recommended Porting Selection Menu (Pick What You Want!)

Reply with the items you want ported into **ViLLaiN Irc Android**:
- [ ] **A. Normal Color & Affix Studio** — FG/BG picker (classic 16 + extended 99), Bold, Underline, Italic, custom Prefix/Suffix, and live Compose preview.
- [ ] **B. Curated Decorative Frame Presets** — Choose: *Top 25–30 clean OLED-friendly presets* (e.g., `KooL.1–12`, `Dark_UK`, `psyKo`, `jol`, best `Design-*`, `ColorZ-*`, `AriF-*`) OR *Full 130-preset catalog* (minus broken/300-space spam lines).
- [ ] **C. Algorithmic Text Transformers** — Pick from: `[B][L][O][C][K]`, `Rainbow` (`randcol`), `Ascii`, `Confusion`, `Black-White`, `Matrix` (Crimson + Emerald OLED variant).
- [ ] **D. Channel Nick Auto-Wrapper** — Automatically wrap mentioned channel nicks with custom prefix/suffix + optional op/voice prefix (`@`/`+`/`%`).
- [ ] **E. Emotion & BDCHAT Shortcut Expander** — Pick: *Classic IRC Pack (34)*, *BDCHAT / Banglish Pack (46)*, or *Both (80)* + custom user shortcuts editor.
- [ ] **F. Local "Test Design" Preview** — Live Compose preview card inside Settings + `/testcolor <text>` local echo command.
