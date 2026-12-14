# LedgerFlow frontend conventions

Keep the visual style formal. Use the existing dark background, fine borders, serif display headings, restrained gold accents and consistent spacing. Preserve the existing payment animations and reduced-motion support.

Use money(paise) for numeric amounts and amountWords(paise) for the accompanying line. Use the same integer paise value for both and keep the numeric amount prominent. Capitalize every word including And, Only and both parts of hyphenated numbers. Use Indian lakh and crore grouping and singular Rupee and Paisa where applicable.

Show the gold wording directly below Available Balance on Overview, below editable deposit and transfer amounts, on payment review and on receipts including refunds. Keep it readable when it wraps on a narrow phone. Avoid duplicating it across dense transaction tables. Keep invalid input blank. A zero balance reads Zero Rupees Only.

Before shipping, check zero, a single paisa, mixed rupees and paise, lakh and crore values on desktop and mobile. Run node --test tests/amountWords.test.mjs and npm.cmd run build from frontend.
