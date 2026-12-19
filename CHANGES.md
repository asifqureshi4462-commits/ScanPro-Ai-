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
