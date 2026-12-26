# Store listing — English (en-US)

## App name (30 chars max)

```
Pdfrid: Files & PDF Reader
```

(26 characters.)

## Short description (80 chars max)

```
Offline file manager and PDF reader. No internet, no ads, no account.
```

(69 characters.)

## Full description (4000 chars max)

Play accepts a small amount of formatting in the full description: `<b>`, `<i>`, `<u>`, `<br>`
and simple lists. The version below uses plain paragraphs and bullet-style dashes, which
survive every renderer.

```
Pdfrid is a file manager and PDF reader that works entirely on your phone. There is no
account, no ads, and no internet connection at any point: the app does not request the
INTERNET permission, so nothing about your files ever leaves the device through it.

<b>Manage your files</b>
Browse in a list whose folders expand in place, or in an icon grid with thumbnails. Copy, cut,
paste, rename, delete and share, or hold an item and drag it onto another folder to copy or
move it. Existing files are never replaced: a name that is taken gets a number. Folder sizes
are shown as a share of the folder you are in, empty folders stand out, and shortcuts lead to
your usual folders and any SD card.

<b>Preview and edit</b>
Tap a picture to see it with pinch to zoom. Markdown (.md) files open formatted, and can be
edited with buttons for headings, bold, lists and checklists, plus undo and a preview. "Open
with" hands any file to another app.

<b>Read PDFs</b>
Continuous vertical scrolling through the whole document, pages rendered on demand and cached
so a 500-page file opens as fast as a one-pager. Pinch to zoom up to 6x with panning, or
double-tap for a quick 2.5x. Rotate in 90° steps, invert to a night mode for reading in the
dark, and jump around with a thumbnail grid or the page scrollbar on the right edge.

<b>Search, select, copy</b>
Full-text search highlights every match and steps through them one at a time. Long-press a
word to select it, drag either grip to adjust the selection, then copy it, search for it
elsewhere in the document, or hand it to another app — or grab an entire page's text in one
tap from the menu.

<b>Annotate</b>
Highlight, underline and strikethrough by dragging over text; a freehand brush for anything
else; pinned notes and typed text you can drop anywhere and drag to reposition afterwards. Six
ink colours, undo, and a list of every mark in the document that jumps straight to it.
Annotations are kept alongside the app's own data rather than written into the file you
opened — "Export annotated copy" writes a flattened copy with the marks burned in and hands it
to the share sheet, so the original is never modified.

<b>Split and merge</b>
Cut a PDF into separate files by page range (1-3, 5, 8-10, or one file per page), or join
several PDFs into one in whatever order you arrange them. Both go through a real PDF library
that copies pages rather than re-rendering them as images, so text stays selectable, fonts
stay embedded, and file sizes stay small.

<b>Password-protected files</b>
Open them by entering the password once.

<b>Opens from anywhere</b>
Registers for "Open with" and "Share to" on any application/pdf file, so it shows up from a
files app, a browser, an email client, or another app's share sheet.

<b>Permissions, and why</b>
All files access (storage access on older Android versions): to show, copy, move, edit and
delete your files. Refuse it and the PDF reader still works with files you pick or share in.
Install packages: so that tapping an APK file can open Android's own installer, which always
asks you first. The app never installs anything by itself.

<b>Languages</b>
English and Bahasa Indonesia, following your system setting.
```

## Notes for the Play Console form

- **Category**: Tools (Productivity is the common alternative).
- **Tags**: file manager, file explorer, pdf reader, annotate pdf, merge pdf, markdown editor.
- **Contains ads**: No. **In-app purchases**: No.
- **Data safety**: no data collected, no data shared. Files are only handled on the device.
- **All files access declaration** (`MANAGE_EXTERNAL_STORAGE`): choose *File management*.
  Suggested text: "Pdfrid's main screen is a file manager. Users browse, copy, move, rename,
  delete and edit files of any type in any shared folder and on SD cards. The Storage Access
  Framework and MediaStore do not cover managing arbitrary files and folders across storage."
  Google may also ask for a short video of the feature.
- **Install packages declaration** (`REQUEST_INSTALL_PACKAGES`): choose the file management
  use. Suggested text: "When a user taps an APK in the file manager, Pdfrid passes it to the
  system installer, which asks for confirmation. The app never installs or updates packages
  by itself."
- If Google refuses the second one, removing that permission only costs opening APK files.
