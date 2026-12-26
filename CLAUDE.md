# pdf-lite (Pdfrid)

An offline file manager and PDF reader: browse, copy, move and delete files; scroll, search,
annotate, split and merge PDFs.
`applicationId` `id.larus.pdf`, minSdk 28, Kotlin + Compose + Material 3.
Read the repo-root `CLAUDE.md` for the house style first.

## Build

```
./build.sh              # debug APK
./build.sh test         # unit tests — page-range parsing, transforms
./build.sh install
./build.sh release      # release APK, signed when keystore.properties exists
```

## The hard rules

- **Storage access is for the file manager only, and there is no `INTERNET` permission.** The
  reader must keep working with access refused. Do not add a network call — that claim is on the
  store listing and in the README.
- **File operations never overwrite, and never delete a source before its copy is complete.**
  Both live in `files/FileOps.kt` and are covered by `FileOpsTest`; keep them there.
- **The Markdown editor is the one place that replaces a file**, through `TextFiles.save`: written
  beside it, synced, then renamed over it, and never over a version it has not read.
- **Never open a `PdfSession` in the background.** The sandbox process dies with its last
  document, and an open that lands meanwhile hangs. PDF previews in the listing are saved by the
  reader (`Thumbnails.keepFirstPage`), not rendered while browsing.
- **A moved PDF takes its marks and reading position along.** They are keyed by URI, so every
  move or rename has to go through `FilesViewModel.settle`.
- **The original file is never modified.** It is a content URI the app may not even be allowed to
  write. Annotations live beside the app's data, keyed by document; "Export annotated copy"
  flattens them into a *new* file handed to the share sheet.
- **Rendering goes through `androidx.pdf`**, which runs the renderer in an isolated process, so a
  hostile PDF cannot take the app down. Do not fall back to the platform `PdfRenderer` in-process.
- **minSdk 28 exists for a reason**: text search/selection APIs are `since=35` on the platform
  renderer; `androidx.pdf` backports them to 28. Raising or lowering that floor is a product
  decision, not a cleanup.

## Layout

| Path | What lives there |
|---|---|
| `files/` | File model, outline order, file operations, storage access, thumbnails. |
| `ui/QuickLook.kt`, `MarkdownText.kt` | In-place preview of pictures and Markdown. |
| `ui/EditorScreen.kt`, `EditorViewModel.kt`, `MarkdownEdits.kt` | The Markdown editor. |
| `ui/FilesScreen.kt`, `FilesViewModel.kt` | The file manager: list, grid, drag and drop. |
| `pdf/PdfSession.kt` | The open document — pages, text, search, selection. |
| `pdf/PageCache.kt` | On-demand page rendering and caching; re-renders at zoom instead of upscaling. |
| `pdf/PageTransform.kt` | Zoom/pan/rotate maths. Pure, unit-tested. |
| `annot/` | Annotation model, on-disk store, and the flattening exporter. |
| `tools/PdfTools.kt` | Split and merge by copying page objects — text, fonts and vector art must survive. |
| `data/Recents.kt` | Recent documents and the page you stopped on. |
| `ui/ViewerScreen.kt`, `ViewerViewModel.kt` | The reader. The big ones. |
| `ui/ToolsScreen.kt`, `ToolsViewModel.kt` | Split/merge UI. |

## Scope

Deliberately not a PDF suite: no OCR, image conversion, scanning, form filling or page reordering.
A feature request in those directions is a "no" unless the owner says otherwise.
