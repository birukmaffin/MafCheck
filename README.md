# Receipt Check (Android)

Checks CBE payment screenshots against CBE's official receipt (via the QR code), field by field.

## Run it
1. Install Android Studio (Koala or newer, JDK 17). Open this folder; let Gradle sync (needs internet).
2. Plug in your phone (USB debugging on) and press Run.
3. In the app: pick the bank, type the last 4 digits of YOUR account (deposits must go there), pick a receipt image.

## Use inside other apps
- Share: Telegram/WhatsApp/Gallery -> Share -> "Check receipt".
- Floating bubble: switch it on (allow "display over other apps", notifications, photos). Tap the bubble to check the newest image.
- Auto-check: switch it on to check every new image/screenshot automatically; results pop up over the current app.

## How a check works
image -> QR + OCR -> QR host must be exactly mbreciept.cbe.com.et -> download CBE's official receipt
-> compare ID, amount, sender, receiver, both account last-4, date/time -> verdict
Verdicts: Verified / Mismatch (lists fields) / Fake (QR not CBE, or CBE has no such receipt) / Already used / Can't verify.
Anything unreadable fails safe (never "Verified").

## Banks
- CBE: QR -> official receipt (format confirmed on a real receipt).
- Telebirr (beta): QR link or, with no QR, the transaction number -> transactioninfo.ethiotelecom.et/receipt/{id}.
- Bank of Abyssinia (beta): QR link or FT reference -> cs.bankofabyssinia.com/slip.
- Beta = page layout guessed from third-party docs. Unreadable screenshot fields are skipped (ID and amount are still required) and you MUST set your account/phone last 4 digits for that bank.

## Add another bank
Write a class implementing `BankAdapter` (see banks/CbeAdapter.kt), add it to `BankRegistry`.

## Known limits
- Only receipts WITH a QR code are verified. No QR = "Can't verify" (check your own balance/SMS).
- CbeAdapter assumes the QR link serves the PDF (or readable HTML). If CBE changes it, fix CbeParser.
- "Already used" triggers on re-checking a receipt you already verified, even your own.
- Unit tests: app/src/test (run with ./gradlew test).
