# Resume & Biodata

The **Resume & Biodata** tab (its card on Home is the only entry point) has two builders. Its first screen offers two large actions,
**Create a professional resume** and **Create a biodata**, followed by the saved drafts of each kind. Everything
runs on the phone, so drafts, photos and exports never leave it.

The resume builder starts from one of 15 templates, lays it out in one of 7 designs and exports PDF, Word or
PowerPoint. Nothing has to be filled in: any empty field, entry or section is left out of every export. The biodata builder is described in
[Biodata](#biodata) below.

## Templates

One template per field, each with its own section order, sample text, font and accent colour:

| Template | Section order (default) | Photo frame |
| --- | --- | --- |
| Software and IT | Summary, Skills, Experience, Projects, Education, Certifications | |
| Core engineering | Summary, Experience, Skills, Projects, Education, Certifications | |
| Arts | Summary, Exhibitions, Experience, Education, Skills, Awards | ✓ |
| Marketing | Summary, Experience, Skills, Education, Certifications | |
| Finance and accounting | Summary, Experience, Education, Skills, Certifications | |
| Data science and AI | Summary, Skills, Experience, Projects, Education, Certifications | |
| Healthcare | Summary, Licences and Certifications, Clinical Experience, Education, Skills | ✓ |
| Teaching | Summary, Teaching Experience, Education, Certifications, Skills | |
| Graphic design | Summary, Skills, Experience, Selected Work, Education | ✓ |
| Fresh graduate | Career Objective, Education, Academic Projects, Internships, Skills, Certifications, Achievements | |
| Business and management | Summary, Experience, Education, Skills, Certifications | |
| Legal | Summary, Bar Admission, Legal Experience, Education, Publications, Skills | |
| Human resources | Summary, Experience, Skills, Education, Certifications | |
| Operations and supply chain | Summary, Experience, Skills, Education, Certifications | |
| Academic CV | Research Interests, Education, Academic Appointments, Publications, Grants and Awards, Teaching, Skills | ✓ |

Changing the template later keeps all text and the user's section order; only the look (font, accent and design)
changes.

## Designs

Each template starts in the design that suits its field, and the user can pick any other one in the editor
(`ResumeDesign`, laid out by `ResumeDesigner`):

| Design | Layout | Default for |
| --- | --- | --- |
| Classic | One column, exactly the original ATS layout | Academic CV |
| Executive | Dark side column on the right with photo, skills, education, languages | Core engineering, Finance, Business |
| Modern | Accent side column on the left | Data science, Healthcare, Human resources |
| Professional | Plain right column, header banner with a round photo | Software, Operations |
| Creative | Tinted right column, header banner | Arts, Marketing, Graphic design |
| Spotlight | Full-width accent banner with the photo on the left | Teaching, Fresh graduate |
| Minimal | One column, generous white space | Legal |

Short sections (skills, languages, certifications, courses, achievements, interests) go to the side column; each
section can be forced to the main or side column. The photo can be round (default) or rectangular. Languages and
other short entries can carry a 1 to 5 dot rating.

In PDF the two-column designs are drawn by `ColumnPdfWriter` (the side and main columns flow onto further pages on
their own). Word gets the same content as a borderless table, so it stays editable. Classic still goes through
`DocumentPdfWriter`, exactly as before.

## Why the output is ATS-friendly

Applicant tracking systems read text in order and look for standard headings. The Classic and Minimal designs are
the safest for strict portals; the other designs keep every word as real text too, but in two columns. Classic:

- (Classic and Minimal) is a single column of real, selectable text (nothing is drawn as a picture except the optional photo);
- uses real heading paragraphs for section names and real bullet lists in both PDF and DOCX;
- puts the name and contact details in the body, not in a page header or a text box;
- writes email addresses and links as real links;
- places the optional photo in a borderless two-cell row beside the name, so parsers read the name first.

## Editing

- **Sections:** Summary, Experience, Education, Skills, Projects, Certifications, Achievements, Languages, Courses,
  Volunteering, Interests and any number of Custom sections.
  Each can be renamed, hidden from the export, moved up or down, or deleted; entries inside a section move too.
- **Look:** font (sans, serif, narrow, mono), body text size 9–13 pt in half points (headings scale with it), accent
  colour, and A4 or US Letter paper.
- **Photo:** picked with the system photo picker, placed in a 35 × 45 frame with pinch and drag, then cropped and
  resized to 413 × 531 px (the 350 × 450 and 413 × 531 sizes asked for in India both fit this frame) and stored as
  JPEG with the draft.
- Drafts save automatically (about half a second after the last change, and when the editor closes).

## Export and re-opening

- **PowerPoint** (`ResumeSlides`, written by `PptxWriter`): a 16:9 profile slide with the photo, name and summary,
  then one slide per section (long sections continue on more slides).
- **PDF** (Classic) is laid out by the same engine as Word to PDF (`DocumentPdfWriter`) and previewed in the app from the
  exported file. **DOCX** is written by `:core-office`'s `DocxWriter`.
- Exports go to the job cache first; Save uses the system "Save as" dialog, Share uses the share sheet. Job files
  are deleted when the next export starts, when the editor closes and by the start-up sweep.
- The DOCX carries the draft's JSON in a custom XML part, so **Open an exported Word file** turns it back into an
  editable draft (as a new draft, without the photo). Other Word files are rejected with a clear message.

## Storage

Drafts are `files/resumes/<id>.json` and `files/resumes/<id>.jpg` in app-private storage. Writes go to a
temporary file that is then renamed. Backup is disabled app-wide, so drafts stay on the phone. The photo can only
be stored from this app's own cache (the cropped job output).

## Biodata

There are twelve designs (`BiodataTemplates`); the seven premium ones are listed first and marked New:

| Design | Kind | Look |
| --- | --- | --- |
| Royal maroon | Marriage | Deep maroon page, gold filigree corners, round photo |
| Emerald | Marriage | Emerald green page with a gold royal frame |
| Royal purple | Marriage | Purple page, gold pill headings, photo at the top |
| Saffron card | Marriage | Cream page, ornate red and gold frame, red tab headings |
| Golden ivory | Marriage | Ivory page, gold filigree, soft gold bands |
| Rose garden | Marriage | Blush page with rose sprays and a round photo |
| Studio dark | Portfolio | Dark page with amber accents |
| Traditional | Marriage | Serif, maroon and gold, ornate double border with corner diamonds, ornamental headings |
| Classic | Marriage | Serif, navy and gold, double border, headings on a tinted band |
| Modern | Marriage | Sans, teal, single frame, underlined headings |
| Photographer | Portfolio | Sans, charcoal and amber, no border, a large showcase photo, then work samples |
| Creative | Portfolio | Sans, rust and indigo, corner brackets, banded headings, photo grid |

**Marriage biodata** has these sections:

* Personal details, with age worked out from the date of birth.
* Cultural and astrological details (religion, caste, gotra, rashi, nakshatra, manglik and so on). The section can
  be switched off with one switch, and each of its fields can be hidden on its own.
* Education and career.
* Family background.
* Partner expectations.
* Contact details.

An optional invocation line (Shri Ganesh, Om and others, or the user's own text) prints at the top, and an About me
paragraph can follow the name.

**Your own details.** Every section has *Add your own detail*: a label and value pair (up to 30 in all) printed in
that section, for anything the fixed fields don't cover. Every field is optional; a biodata with only a name exports.

**Portfolio** has an about section, skills, equipment and services, client experience, and work samples.

**Photos.** Photos are optional, up to 5. Each photo is cropped in the app with a portrait 3:4, square, 4:3
or original frame, and stored as a JPEG with a long side of at most 1600 px. A marriage biodata starts with a
portrait frame. A portfolio starts with a square profile photo, and later photos keep their own shape. Any photo
can be made the main one, moved or removed. Printed photos are fitted to their slot without distortion.

**Preview and export.** The editor has an Edit/Preview switch. Preview renders the real PDF with `PdfRenderer`,
and while it is shown the PDF is made again a moment after each change. Export writes a high-resolution PDF
(photos keep their full stored resolution) or a Word file. The printed labels follow the app language, English
or Hindi.

Drafts are stored as `files/biodata/<id>.json`, with photos in `files/biodata/<id>-<key>.jpg`. Ids and keys are
letters and digits only. Orphaned photos are deleted on save.

## Code map

| Piece | Where |
| --- | --- |
| Model, JSON, edits, templates, renderer, use cases | `core-domain/.../resume/` |
| PDF and DOCX export, embedded-data reader | `core-processing/.../convert/AndroidDocumentExporter.kt` |
| Draft storage | `core-storage/.../resume/FileResumeRepository.kt` |
| Biodata model, templates, renderer, use cases | `core-domain/.../biodata/` |
| Biodata storage | `core-storage/.../biodata/FileBiodataRepository.kt` |
| Resume designs and slides | `core-domain/.../resume/ResumeDesigner.kt`, `ResumeSlides.kt` |
| Two-column PDF, round photos | `core-processing/.../convert/ColumnPdfWriter.kt`, `ShapedPictures.kt` |
| Page borders and backgrounds (biodata designs) | `core-processing/.../convert/PageBorderPainter.kt`, `OrnamentPainter.kt` |
| UI | `feature-resume` (`ResumeTab`, `BiodataScreens.kt`, `BiodataViewModel`) |

Tests: `ResumeTest` (domain), `ResumeDocxTest` (every template to DOCX and back), `ResumeViewModelTest`,
`ResumeDesignTest` (every design and the slide deck), and on the emulator `ResumeExportTest` (every template to PDF,
every design to PDF, Word and PowerPoint, and a name-only resume in every design) and
`ResumeScreensTest`. For biodata: `BiodataModelTest` and `BiodataRendererTest` (every design with no photo up to 5, and with only a name),
`BiodataViewModelTest`, and on the emulator `BiodataExportTest` (every design with 0 to 5 photos, written to PDF and
Word and read back).
