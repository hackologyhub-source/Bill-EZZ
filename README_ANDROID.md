# Billezz Pro for Android

The Billezz Pro POS packaged as a phone/tablet app. It runs entirely on the device: no server, works offline,
data is stored on the phone. This folder is a normal **Android Studio project** (Gradle + a WebView host).
No Node.js, npm or Capacitor is needed any more.

## Build the APK in Android Studio
1. Install Android Studio (Ladybug or newer). Let it install the Android SDK when asked.
2. **File > Open** and choose this folder (the one that contains `settings.gradle`).
3. Wait for "Gradle sync" to finish (first time it downloads Gradle and libraries, so you need internet).
   If Android Studio offers to install **Android SDK Platform 34**, accept.
4. **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
5. Click **locate** in the popup. The file is `app/build/outputs/apk/debug/app-debug.apk`.
6. Copy it to the phone, tap it, allow "Install unknown apps", install.

Or press the green Run button with a phone (USB debugging) or emulator selected to install directly.

### Build it on GitHub instead (no Android Studio needed)
1. Create a repository and upload the **contents** of this folder so that `settings.gradle` and `.github` sit at the
   top level of the repo (not inside a sub-folder). Make sure `gradle/wrapper/gradle-wrapper.jar` is uploaded too.
2. Open the **Actions** tab > **Build Billezz Pro APK** > **Run workflow**.
3. When it finishes (about 5 minutes), download the **BillezzPro-apk** artifact and unzip it to get `app-debug.apk`.

### From the command line (optional)
Windows: `build_apk.bat`   |   Mac/Linux: `./build_apk.sh`   ->  `BillezzPro.apk` in this folder.

### Release APK / Google Play
Build > Generate Signed Bundle / APK lets you create your own key. Or copy `keystore.properties.example` to
`keystore.properties`, fill it in, and run `./gradlew assembleRelease` (or `bundleRelease` for the Play Store .aab).
Without `keystore.properties` the release APK is signed with the debug key (fine for your own devices only).

## Logo and app name
The app name is **Billezz Pro** and the launcher icon, round icon, adaptive icon and start-up screen all come from
`branding/billezz-pro-logo.png`. To change the logo, replace that file and run `python3 scripts/generate_icons.py`
(needs `pip install pillow`), or use Android Studio: right-click `app/res` > New > Image Asset.

## Where things are
- `app/src/main/assets/www/` the POS web app (index.html and friends). Edit here, then rebuild.
- `app/src/main/java/com/bizpos/app/MainActivity.java` WebView host: camera permission, file picker, share and save.
- `app/src/main/res/` icons, splash and app name (`values/strings.xml`).
- `scripts/fetch_offline_assets.py` optional: bundles fonts and the Excel library so they work with no internet.

## Tablet layout and invoice (v1.1)
- On screens 960px wide or more (tablets, landscape): icon rail with a hamburger drawer, products on the left and a permanent
  **Orders** cart panel on the right (Add Customer Details, Item / Sub Total / Tax, Clear Order, Save Order, Print, Bill).
- **Select Customer** side panel: Existing Customer (search by contact, name or TAX No) and New Customer
  (mobile, name, address, TAX No, Save for later, Load From Contact from the phone's contacts).
- **Customer Management** table (Sl No, Contact, Name, TAX Number, Outstanding Balance, Total Sales) with Download.
- **Inventory** has Download and Bulk Inventory Upload buttons. **Expenses** has Expenses / Other Expenses / Expense Category
  tabs and a table with Tax Amount, Created by, Invoice Reference and TAX No.
- **Invoice** now prints in the itemised style: business details, INVOICE, date and number, customer details, ITEM/QTY/RATE/TOTAL,
  Items, Total Qty, Sub Total, Total, Payment Mode (Cash / Online / ...) and "Powered by Billezz Pro".
  Settings > Receipt lets you switch back to the compact layout or hide "Powered by".
- The print button opens the Android print dialog (printers, Save as PDF).

## What works on the phone
- Selling, quotes, bills, stock, purchases, customers, credit, expenses, reports, backup and restore.
- Camera permission prompt for barcode scanning (needs a phone whose WebView supports barcode detection).
- Share receipts, PDFs, CSV and Excel files through the Android share sheet. Files are also saved in Documents/Billezz Pro.

## Known limits
- Silent Windows/LAN thermal printing and the cash-drawer kick belong to the desktop app and are not in the APK. Printing goes through the Android print dialog.
- The Windows licence screen is not included. Add Android licensing before selling the APK.
- Phone and desktop keep separate data. Move data between them with Backup and Restore.

## Subscription and licensing (v1.2.0)
- New **Subscription** page (drawer / side rail) with 4 tabs: **Plans** (Free, Pro, Premium, Max, 1 month / 6 months / 1 year), **Compare**, **Activate** (device ID + licence key) and **History**.
- Free: 100 bills per month, 1 user. Pro: unlimited bills, export, contacts. Premium: 3 users, Windows app, staff accounts. Max: 10 users, priority support.
- Keys are made with the **BillezzPro-KeyGenerator** and verified offline. Edit prices, currency and your contact/payment details in `app/src/main/assets/www/license-config.js`.
- The app contains only the public key (`license-pubkey.js`). Replace it if you create your own key pair.

### Prices, currencies and payment
All prices are in Naira in `license-config.js` (Pro 4,000 / 45,000 a year, Premium 6,000 / 65,000, Max 8,000 / 85,000; the 6-month prices are placeholders to adjust). The Plans tab has a currency selector (NGN, USD, GBP, EUR, CAD, AUD, GHS, KES, ZAR, XOF, AED, INR, CNY): amounts convert automatically with live rates when the device is online, and the built-in `rate` values offline. Add or remove currencies in the same file.
Buy Now offers **bank transfer** (fill `payment.transfer`) and **Visa / Mastercard** through a payment page from Paystack, Flutterwave, Stripe etc. (put its link in `payment.card.link`, or one per plan in `payment.card.links`). Card details are never handled inside the app. After paying, the customer sends the Device ID and proof on WhatsApp and you issue the key.

## New in 1.3.0
- **Phone barcode scanner** (Google code scanner; needs Google Play services, no camera permission). Scan repeatedly in New Sale; scan a code into a product form.
- **14-day free Premium trial** (Subscription > Plans, once per device; not on the Windows app).
- **Renewal banners** on Home (licence ending within 7 days, trial ending, expired).
- **Debt Reminders** page (WhatsApp / SMS to customers who owe, editable message).
- **Cash Up** page (count notes, compare with expected cash from sales, payments and expenses, save history).
- **Loyalty points** (Customers > Loyalty): earn on charged bills, redeem as a discount.

## Round 2 additions (still 1.3.0)
- **Barcode Labels** page: pick products and copies, print EAN-13 or Code 39 labels in 2 to 5 columns (Pro and above).
- **Purchase Orders** page: build an order (or add all low-stock items), send it to the supplier on WhatsApp, then "Goods received" updates stock and the supplier ledger (Pro and above).
- **Variants** (Inventory > Variants): makes one product per option, for example Shirt - Red / M. **Break bulk**: turns cartons into single units.
- **Branches** (Max): separate data per branch, switch from the Branches page, transfer stock between branches. Each branch has its own sales and customers.
- **Languages**: Igbo, Hausa, Yoruba added and French extended (Settings > Languages, marked Beta). The translations cover the main screens and buttons and were machine-written, so please have native speakers review them. To correct a phrase, search for the English text in `www/index.html` (the block marked "extra translations") and edit it, then rebuild.

## Round 3 (1.4.0): online payment and cloud backup
Set `server.url` in `license-config.js` to your Billezz server (see `../BillezzPro-Server/README_SERVER.md`). The Buy Now window then shows **Pay now** (Paystack, optionally Flutterwave) and the licence activates by itself after payment. **Cloud Backup** appears in the menu for paid plans. With no server address both stay off.

## Hosting the sync hub on a tablet

Settings > PC Sync > "Host the hub on this tablet" starts the same sync hub the PC uses (port 8787).
It keeps running with the screen off (foreground notification). Other tablets, phones and PCs on the same
Wi-Fi (or this tablet's hotspot) use the address shown, plus the shop code and key.

If the PC hub is down: host on a tablet, then on each device use Settings > PC Sync > Switch hub and enter
the tablet's address. Switch every device to the same hub, and do not switch back to a hub a device used before;
instead stop syncing on that device and join the tablet's hub.
