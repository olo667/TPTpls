# TPTpls — a language server for TPTP

An LSP server for the [TPTP](https://tptp.org) language, written in Scala 3.
Status: v0.2.1 — syntax diagnostics, document outline, include resolution and include navigation. FOF type checking (symbol arities and kinds, variables, roles, defined words, duplicate names). TFF type checking (TF0, TF1 and TXF with arithmetic: declared types, overloading by arity, polymorphism, `$let`/`$ite`).
See the [roadmap](docs/ROADMAP.md) for planned features.

## Build and run

Requires JDK 22 or newer (CI builds on 25), sbt, and `make` with a C compiler (for the formatter's JJParser
library, built into the jar for the build machine's platform). JJParser is a git submodule: clone with
`git clone --recurse-submodules`, or run `git submodule update --init` in an existing clone.

```sh
sbt test             # all tests
sbt server/assembly  # builds server/target/scala-3.3.8/tptp-lsp.jar
java -jar server/target/scala-3.3.8/tptp-lsp.jar   # speaks LSP on stdin/stdout
```

## Releases

Pushing a tag `vX.Y.Z` (matching the version in `build.sbt` and `vscode/package.json`) runs the CI release:
the GitHub release gets `tptp-lsp.jar` (for Neovim and other editors) and `tptp-lsp.vsix` (VS Code, with the
jar bundled; needs Java 22 or newer on the `PATH`). With the repository secrets `VSCE_PAT` / `OVSX_PAT` set, the
extension is also published to the VS Code Marketplace / Open VSX. The latest jar is always at
`https://github.com/olo667/TPTpls/releases/latest/download/tptp-lsp.jar`.

## Formatting

Document formatting (`textDocument/formatting`) lays the whole file out as TPTP4X does, by calling
[JJParser](https://github.com/TPTPWorld/JJParser) (`native/jjparser`, a git submodule, unchanged) in-process
through Java's foreign function API. A small entry point (`native/TPTPFormat.c`: text in, text out) opens no
files, expands no includes and writes nothing to stdout. It is only given text the server's own parser accepts: on an error JJParser prints
and exits.

- Only a document without syntax errors is formatted, and only output the server's own parser reads back
  without errors is applied; otherwise the document is left as it is (the reason is logged).
- Range formatting (`textDocument/rangeFormatting`, e.g. `gq` in Neovim) formats every record the range
  touches, whole, and leaves the rest of the file as it is; only those records need to be free of syntax errors.
- JJParser drops comments inside a record, so the server first moves each to a line of its own before the
  record, in order. A trailing `% comment` after a record moves to the next line; a block comment is followed
  by a blank line.
- The jar contains the library for the platform it was built on (CI: Linux x86_64). Elsewhere the server
  does not offer formatting.

## Settings

Passed as `initializationOptions` or via `workspace/configuration` (section `tptp`):

| Setting | Default | Meaning |
|---|---|---|
| `tptpRoot` | env `TPTP` | TPTP library root, searched last for `include`s |
| `debounceMs` | `200` | delay after the last edit before re-checking |

Includes are resolved against the including file's directory, then each workspace folder, then `tptpRoot`.

## Neovim

To try the server without touching your own configuration, build the jar and start Neovim with the
bundled test config (filetype detection, minimal highlighting, keys for definition/outline/diagnostics/formatting;
`<space>?` lists them). `editors/demo/showcase.p` exercises every feature: error repair, missing and
cyclic includes, errors in included files, formula selections, outline and go-to-definition.

```sh
sbt server/assembly
nvim -u editors/nvim/init.lua editors/demo/showcase.p
```

On macOS Terminal.app, the profile must declare the terminal as `xterm-256color` (Settings → Profiles →
Advanced → "Declare terminal as"); with e.g. `vt100`, Neovim prints garbage such as `$<2>`. The test
config warns about this at startup. `TERM=xterm-256color nvim …` works too.

It uses `$TPTP`, or `~/.cache/tptp-lsp/TPTP-v9.3.1` from `scripts/fetch-tptp.sh`, as the TPTP root.
To add the server to your own configuration instead:

```lua
vim.filetype.add({ extension = { p = 'tptp', ax = 'tptp' } })
vim.api.nvim_create_autocmd('FileType', {
  pattern = 'tptp',
  callback = function(args)
    vim.lsp.start({
      name = 'tptp-lsp',
      cmd = { 'java', '-jar', '/path/to/tptp-lsp.jar' },
      root_dir = vim.fs.root(args.buf, { '.git' }) or vim.fn.getcwd(),
      init_options = { tptpRoot = os.getenv('TPTP') },
    })
  end,
})
```

## Known issues

This is an alpha. Known problems, to be addressed in later versions:

- **Large files still cost memory.** The syntax tree retains about 15 bytes per byte of text, and
  parsing peaks at about 35–50 bytes per byte (measured on 6–72 MB axiom files). Included files are
  cached with their full tree, so the largest TPTP axiom sets (`CSR002+5.ax`, 477 MB) need a heap of
  many GB.
- **Extremely deep nesting fails.** The analysis thread has a 256 MB stack (the deepest TPTP library
  formula, in `HWV063+1.p`, needs 32 MB); a formula nested beyond that leaves the file without diagnostics.
- **The TPTP library test has no size limit**, so with the default test heap it runs out of memory on
  the largest axiom files. The mutation runner skips files over 256 KB instead (`--max-size-kb`).
- **Some repairs are imprecise.** A deleted `)` is often reported at a later position where it would
  also fit; a wrong operator (`p § q`, `~ [X]` instead of `! [X]`) is reported with ANTLR's generic
  messages, or as two unexpected tokens.
- **A closed document can keep its diagnostics** if its analysis finishes at the moment it is closed.
- **Settings pulled via `workspace/configuration` are not re-read** when the client reports a change;
  restart the server after changing `tptpRoot`, which also cannot be unset once set.
- The "cannot find included file" message can list the same directory twice.
- Only `file:` documents are analysed; unsaved, untitled buffers get no diagnostics.
- Comments are dropped after lexing (no hover or folding); the grammar keeps them on a hidden channel.
- **Very large records are slow to re-check.** A single record of several hundred KB (e.g. the LCL
  modal-logic encodings, up to 250 KB per formula) takes seconds to parse, and longer when broken.
- **FOF formulas nested in their first operand parse slowly.** For `((p & q) & r) & …`, ANTLR scans
  ahead through the left operand before it can choose a grammar alternative, once for every level, so
  parsing time grows quadratically with this kind of nesting. The grammar converter's postprocessor
  left-factors only the TFF formula rules; FOF (and THF) are to follow.
- **NX0 (non-classical TFF) is not type-checked.** Records with modal connectives or atoms, and `logic`
  specifications, are parsed and outlined but get no type or `$`-word checks.
- **Undeclared symbols used as terms may be `$i` or `$o`.** TPTP gives them the default type `$i`, but TXF
  problems pass undeclared predicates as Boolean arguments (`SWX228_1.p`), so a `$o` argument is accepted too.
- **Testing covered FOF and TFF.** The parser handles every TPTP language (THF, TFF, TCF, FOF, CNF, TPI)
  with the same error repair, outline and include handling; the syntax mutation tests ran on FOF files,
  the type checks on the FOF and TFF library problems; the other languages are covered by a few
  hand-written test inputs.

## Grammar

`core/src/main/antlr4/TPTP.g4` is generated from the TPTP BNF (SyntaxBNF-v10.0.0.1, vendored next to it) by the
BNF-to-ANTLR meta-grammar converter and its TFF postprocessor, which left-factors the TFF formula rules so that parsing
time grows linearly with formula nesting (`TPTP_optimized.g4` at commit `0372bbc` in jzxia/TPTP_SyntaxBNF, branch
`feat__BNF2ANTLR_postprocessor`, named `TPTP` as the postprocessor names its output). It is used unedited. Problems
are fixed in the converter, not locally.

Files of the TPTP library that still fail to parse are listed in
`core/src/test/resources/corpus-known-failures.txt`.

## Tests

- `UPDATE_GOLDEN=1 sbt 'core/testOnly tptp.syntax.GoldenSuite'` regenerates CST snapshots (review the diff!).
- `TPTP=/path/to/TPTP sbt 'core/testOnly tptp.syntax.CorpusSuite'` parses the whole TPTP library's FOF files.
- `sbt 'core/testOnly tptp.mutation.*'` runs the mutation tests on the committed TPTP sample
  (`core/src/test/resources/corpus`, included in cooperation with TPTP; re-create it with
  `scripts/fetch-sample.sh`).

## Mutation testing

Each corpus file is mutated many times (seeded, reproducible) and every mutant is parsed:

| Mutation | Must produce an error | Precise result |
|---|---|---|
| delete a term, formula or variable | yes | `MissingElement` at the gap |
| delete `)`, `]` or `).` | yes | `MissingToken` of that kind at the gap ("displaced" if elsewhere) |
| insert a stray `§` | yes | `UnexpectedToken` holding it |
| duplicate a `,` | yes | an error at the extra comma |
| truncate inside a record | yes | an error at the end |
| typo in a keyword, name or operator | no (may still be valid) | an error at the typo |

Invariants fail the run: no exception, at most 2 s per file, no error before the mutated record
(the record before it for keyword typos), and all other records parse exactly as before.
Precision is reported, not enforced.

Full run on the TPTP library (downloads ~1 GB once into `~/.cache/tptp-lsp`):

```sh
sbt "core/Test/runMain tptp.mutation.MutationRun --tptp $(scripts/fetch-tptp.sh) --per-kind 5 --seed 1"
```

Results for v0.0.1 (TPTP v9.3.1, all 10,156 FOF problem and axiom files up to 256 KB, 5 mutants per
kind and file, seed 1, 300,618 mutants in 27 minutes): no crashes, no errors before the mutated record
and no changes to other records; 167 mutants in 29 files with records of up to 250 KB exceeded the time
limit.

| Mutation | Exact | Displaced | Other error | No error |
|---|---:|---:|---:|---:|
| delete a term, formula or variable | 99.4% | – | 0.6% | – |
| delete `)`, `]` or `).` | 67.8% | 31.6% | 0.5% | – |
| insert a stray token | 99.2% | – | 0.8% | – |
| duplicate a comma | 100% | – | – | – |
| truncate inside a record | 100% | – | – | – |
| typo | 29.7% | – | 1.1% | 69.2% (still valid) |

Options: `--per-kind N`, `--seed S`, `--files N` (first N files only), `--max-size-kb N` (default 256),
`--parallel-kb N` (total size of files mutated at once, default 6144; bounds memory), `--out DIR`
(default `target/mutation-report`). The report (`report.md`, `mutants.csv`, `unparsable.txt`) lists
every invariant violation and examples of imprecise results; the exit code is 1 if any invariant fails.

## Acknowledgements

- The syntax tree's node classes are based on the TPTP AST of
  [scala-tptp-parser](https://github.com/leoprover/scala-tptp-parser) (`leo.datastructures.TPTP`),
  Copyright (c) 2021-2026 Alexander Steen, MIT License ([`licenses/scala-tptp-parser.txt`](licenses/scala-tptp-parser.txt)).
- The TFF type checks were cross-checked against the input processing of
  [Leo-III](https://github.com/leoprover/Leo-III); no code was taken from it.
- The grammar is generated by Jiazhen Xia's BNF-to-ANTLR converter
  ([jzxia/TPTP_SyntaxBNF](https://github.com/jzxia/TPTP_SyntaxBNF)) from the TPTP BNF by Geoff Sutcliffe.
- Formatting uses [JJParser](https://github.com/TPTPWorld/JJParser) by Geoff Sutcliffe
  (`native/jjparser`, a submodule pinned to an upstream commit, GPL-3.0); the jar and
  the VS Code extension include the library built from it and `native/TPTPFormat.c`, which is GPL-3.0 too,
  with JJParser's license (`tptp/format/JJParser-LICENSE.txt` in the jar).
