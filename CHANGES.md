# ScanPro AI - Is update me kya badla (19 Dec 2026)

## Theek kiye gaye masail
1. .env.example se asli API key hata di + root .gitignore add (key Google AI Studio me REVOKE zaroor karein).
2. Room DB: version 4, safe MIGRATION_3_4 (isDeleted/deletedAt), exportSchema=true, ab har update par data delete nahi hota.
3. AndroidManifest: Theme.MyApplication wapas, configChanges wapas, location permissions hata di, MANAGE_EXTERNAL_STORAGE wapas (File Manager chalne ke liye).
4. SetupWizard se Location step hata diya.
5. SecurityHelper: encrypted prefs fail ho to pehle reset+retry, phir fallback.
6. OCR: saveScannedDocument me 5-page limit hata di, OCR parallel (3 pages ek sath).
7. Purani screens me AI error ab Toast me dikhta hai (pehle chup chap khali aata tha).

## Naye / asli bane features
- Open with / Share to ScanPro (PDF + images) ab sach me import hota hai (MainActivity + ViewModel + MainScreen).
- Offline OCR (ML Kit) ab asal me use hota hai: pehle offline, khali ho ya Urdu/Arabic jaisi language ho to AI fallback.
- Type.kt me poora typography scale, Dimens.kt (spacing/radius tokens).

## Dummy/gumrah-kun cheezein saaf ki
- isOfflineMode / upgradeToPremiumDemo (beikar code) hata diya.
- "Smart Eraser" -> "White Brush Eraser", "CountCam" -> "Tap Counter", "Cloud Backup" -> "Cloud Sync (document list)".

## Saaf kiya gaya
- .trashed-* files, DocumentPreviewScreen.kt.txt, public/, assets/.aistudio

## Abhi baqi (is update me nahi)
- Play Store ke liye: MANAGE_EXTERNAL_STORAGE hata kar File Manager ko SAF par shift karna, drive.readonly scope.
- 588 hardcoded colors / 519 fontSize ka poora UI refactor, localization (strings.xml), TalkBack contentDescription.
- Scan session ko files me rakhna (OOM), PdfEngine page size, userId per document, FTS search, Play Billing/AdMob.

---
# v2 - Naye PDF tools (iLovePDF set) - 19 Dec 2026

## 15 naye tools (Tools tab me, file-type ke hisab se categories me)
| Category | Naye tools |
|---|---|
| PDF | Extract Pages, Page Numbers, Crop PDF, Repair PDF, Edit PDF, PDF Forms, Compare PDF |
| PDF SECURITY | Redact PDF (asli redaction: page picture ban jata hai, chhupa text hamesha ke liye hat jata hai) |
| POWERPOINT | PDF -> PowerPoint (har page ek slide), PowerPoint -> PDF (.pptx) |
| WEB & TEXT | HTML -> PDF (paste HTML/text, website link, ya HTML file), PDF -> Markdown |
| AI & OCR | OCR PDF (Searchable), AI Summarizer, Translate PDF |

## Categories
Tools screen ab file-type ke hisab se groups me hai (PDF, PDF SECURITY, EXCEL, WORD, POWERPOINT, IMAGES, WEB & TEXT, AI & OCR, SCAN, UTILITIES) aur upar chips se filter hota hai. Purane tools ko kuch nahi hua, sirf unki category badli.

## File chunne ke tareeqe (sab single-PDF tools me)
- ScanPro Vault, Files / Google Drive (system picker me Drive, Downloads, WhatsApp wagera sab dikhte hain), Gallery (photo -> PDF), Camera (photo -> PDF).
- Result card me "Save to phone" (Downloads/ScanPro), Share, Open. Android 9 aur purane par storage permission dene par save hota hai.

## Mobile-friendly
Sab nayi screens scroll hoti hain, buttons/chips horizontal scroll ya full-width hain, koi fixed width nahi.

## Naye / badle hue files
- NAYI: util/PdfExtraEngine.kt (sab naye tools ka engine)
- BADLI: ui/screens/PdfToolScreens.kt (14 nayi screens + Camera/Gallery buttons), ui/screens/ToolsScreen.kt, ui/MainScreen.kt (Edit PDF ko editor se jorna), util/PdfToolsEngine.kt (naye file types ke mime, purane Android par save)

## Honest limits
- PDF -> PowerPoint: slides picture-based hain (text edit nahi hota).
- PowerPoint -> PDF: text aur pictures convert hote hain; charts, SmartArt, animations nahi.
- HTML -> PDF: simple pages; JavaScript wali sites khali dikh sakti hain.
- OCR PDF: invisible text layer sirf English/Latin letters ke liye; baqi scripts picture ke roop me rehti hain.
- Translate PDF: asal layout nahi rehta, saaf text PDF banti hai.
- PDF -> PDF/A: shamil nahi (asli PDF/A compliance ke liye ICC profile aur font embedding chahiye, jo yahan reliably nahi ho sakta).
- PDF Forms: sirf text, checkbox, radio aur dropdown fields.

---
# v3 - YouTube Notes (19 Dec 2026)

Naya tool: **AI & OCR > YouTube Notes**. YouTube lecture ka link paste karein, Gemini video dekh kar notes banata hai.

- Cover page: channel ka naam (YouTube se), video ka title, topic, link, language, date.
- Har page par "ScanPro AI" watermark; neeche left me app ka naam, beech me page number, right me "Asif Qureshi".
- Download formats: PDF, Word (DOCX), PowerPoint (PPTX), Markdown, Text.
- Style: text size slider (80% se 160%), font (Sans / Serif / Mono), heading color (6 colors), live preview.
- Download to phone (Downloads/ScanPro), Drive / folder me save (system picker), Share, ScanPro Vault me add.
- Languages: 17 (Hindi, Urdu, English, Arabic, Bengali, Marathi, Gujarati, Punjabi, Tamil, Telugu, Spanish, French, German, Turkish, Indonesian, Chinese, Russian). Urdu/Arabic right-to-left me.
- Gemini API keys: 1 se 5. Ek ki limit khatam ho to app khud agli key use karti hai (ye rotation baqi sab Gemini features me bhi lagta hai).
- Lambi lecture ke liye "Only a part of the video" (From / To time).
- Pichhle notes history me save hote hain, dobara kholkar kisi bhi format me download kar sakte hain.

## Naye / badle files (v3)
- NAYI: util/NotesModel.kt, util/NotesPdfExporter.kt, util/NotesOfficeExporter.kt, util/NotesStore.kt, ui/YoutubeNotesViewModel.kt, ui/screens/YoutubeNotesScreen.kt
- BADLI: data/ai/GeminiService.kt, ui/screens/ToolsScreen.kt, util/PdfExtraEngine.kt (sirf visibility)

---
# v4 - Lambi YouTube video fix (19 Dec 2026)

Error: "input token count exceeds the maximum (1048576)" = video ek baar me Gemini ki limit se bahut badi thi (API key ya code ka fault nahi).

- Video ab by default "low resolution" me padhi jati hai (kam tokens, lecture ke liye kaafi).
- Video ki length YouTube page se pata karke, 30 minute se lambi video **khud 30-30 minute ke hisson me** tod kar notes banati hai, phir sab ko jod kar Key Terms + Summary (+ practice questions) likhti hai.
- Har hissa alag Gemini key se ho sakta hai; per-minute limit aaye to 70 second ruk kar dobara try karti hai.
- Naya switch: "Sharper picture" (slides ka chhota text; 12 minute ke hisse, zyada limit).
- Badli files: data/ai/GeminiService.kt, util/NotesModel.kt, util/PdfExtraEngine.kt, ui/YoutubeNotesViewModel.kt, ui/screens/YoutubeNotesScreen.kt
