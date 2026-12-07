# Campus Print Requests

## Local setup

1. Start Apache and MySQL in XAMPP.
2. Import `schema.sql` into MySQL if the `campus_print` database is not already present.
3. Use the Android emulator build as-is. For a physical phone on the same network, build with `-PPRINT_API_URL=http://<computer-LAN-IP>/PracticalExamination/api/index.php`.

The local API URL is `http://localhost/PracticalExamination/api/index.php`. The database diagram is `erd.svg`. The API is `index.php`; uploaded PDFs are stored in `uploads/`.

## Demo accounts

| Role | Username | Password |
|---|---|---|
| Staff requester | `requester` | `Requester123!` |
| Print operator | `operator` | `Operator123!` |

These are local demonstration credentials. Change them before using the app beyond a classroom demo.

## Build

From the project directory, run `.\gradlew.bat :app:assembleDebug`. The APK is written to `app\build\outputs\apk\debug\app-debug.apk`.

## Upload this backend

Upload the contents of `Campus-Print-Backend.zip` to your hosting `public_html` or document root. Keep `index.php`, `schema.sql`, `erd.svg`, `README.md`, and the `uploads` folder together.

1. Create MySQL database credentials in your hosting control panel.
2. Import `schema.sql` through phpMyAdmin; it creates the `campus_print` database and tables.
3. Edit the `database()` function in `index.php` if the host, database name, username, or password differs from local XAMPP.
4. Open `http://your-domain/index.php?path=requests` after login; use `index.php` as the API base URL.
5. Build the Android app with `-PPRINT_API_URL=https://your-domain/index.php` for hosted HTTPS.
6. Create an HTTPS URL; do not use HTTP cleartext on a public or physical device.
7. Ensure `uploads` exists and is writable by PHP; it stores PDFs, while `.htaccess` prevents direct browser access.

`Campus-Print-Backend.zip` is prepared for easy hosting or space-platform upload. Do not upload MySQL password secrets or the Android project into the public backend folder.
