═══════════════════════════════════════════════════════════════
  RELEASE KEYSTORE — READ FIRST
═══════════════════════════════════════════════════════════════

Generated: Thu Oct  8 22:13:51 +0330 2026

Files in this folder:
  • release.keystore     → The signing key (PKCS12)
  • release.properties   → Password and alias
  • README.txt           → This file

━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

  ⚠️  CRITICAL WARNING  ⚠️

If you LOSE this keystore, you can NEVER update your app
on Google Play Store. Google will reject any APK signed
with a different key.

Back up BOTH files to at least 2 secure locations:

  ☐ Cloud storage (private account)
  ☐ USB drive
  ☐ Password manager
  ☐ Printed paper in a safe

DO NOT:
  ✗ Commit these files to public git
  ✗ Share them online
  ✗ Email unencrypted
  ✗ Store ONLY on this phone

━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

  🔑 Current credentials:

  Alias:    release
  Password: y26rAY0nIrAKq3e4XWZi

  ⚠️ Save these NOW in a password manager.

━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━

  📌 How to use in Google Play Console:

  1. Go to Play Console → Your app → Release → Setup
  2. App signing → Upload your keystore
  3. Use the credentials above

  📌 How to migrate to Android Studio on PC:

  1. Copy both files to: <project>/app/keystore/
  2. In build.gradle.kts add:

     signingConfigs {
         create("release") {
             storeFile = file("keystore/release.keystore")
             storePassword = "..."
             keyAlias = "release"
             keyPassword = "..."
         }
     }

═══════════════════════════════════════════════════════════════
