# Campus Print Requests

## Local setup

1. Start Apache and MySQL in XAMPP.
2. Import `schema.sql` into MySQL if the `campus_print` database is not already present.
3. Use the Android emulator build as-is. On the sign-in screen, set **API URL** to `http://<computer-LAN-IP>/PracticalExamination/api/index.php` for a phone on the same Wi-Fi, or to your hosted HTTPS API URL.

The local API URL is `http://localhost/PracticalExamination/api/index.php`. The database diagram is `erd.svg`. The API is `index.php`; uploaded PDFs are stored in `uploads/`.

## Demo accounts

| Role | Username | Password |
|---|---|---|
| Staff requester | `requester` | `Requester123!` |
| Print operator | `operator` | `Operator123!` |

These are local demonstration credentials. Change them before using the app beyond a classroom demo.

The sign-in screen also has **Create account**. New users can select either role; after account creation, the app returns to sign-in and fills in the new username. Signing in opens the dashboard for the account's stored role.

Role selection is open during sign-up as requested. Before public deployment, restrict `print_operator` account creation to trusted administrators.

## Build

From the project directory, run `.\gradlew.bat :app:assembleDebug`. The APK is written to `app\build\outputs\apk\debug\app-debug.apk`.

## Upload this backend

Upload the contents of `Campus-Print-Backend.zip` to your hosting `public_html` or document root. Keep `index.php`, `schema.sql`, `erd.svg`, `README.md`, and the `uploads` folder together.

1. Create MySQL database credentials in your hosting control panel.
2. Import `schema.sql` through phpMyAdmin; it creates the `campus_print` database and tables.
3. Edit the `database()` function in `index.php` if the host, database name, username, or password differs from local XAMPP.
4. Open `http://your-domain/index.php?path=requests` after login; use `index.php` as the API base URL.
5. Or build the Android app with `-PPRINT_API_URL=https://your-domain/index.php` for hosted HTTPS. The sign-in screen also lets you enter and save the API URL without rebuilding.
6. Create an HTTPS URL; do not use HTTP cleartext on a public or physical device.
7. Ensure `uploads` exists and is writable by PHP; it stores PDFs, while `.htaccess` prevents direct browser access.

`Campus-Print-Backend.zip` is prepared for easy hosting or space-platform upload. Do not upload MySQL password secrets or the Android project into the public backend folder.
