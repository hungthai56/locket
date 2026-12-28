<?php
// Copy to /home/CPANEL_USER/hung-locket-config.php (outside public_html).
return [
 'dsn' => 'mysql:host=localhost;dbname=YOUR_DATABASE;charset=utf8mb4',
 'db_user' => 'YOUR_DB_USER',
 'db_password' => 'YOUR_DB_PASSWORD',
 'invite_code' => 'CHANGE_TO_A_LONG_RANDOM_SECRET',
 'google_client_id' => '',
 'google_client_secret' => '',
 'google_refresh_token' => '',
 // Optional: folder created by the same OAuth client with drive.file scope.
 'drive_folder_id' => '',
 // Optional: absolute path to Firebase service account JSON outside public_html.
 'firebase_credentials' => '',
];
