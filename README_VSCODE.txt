SUBSYNC WEB APPLICATION - VISUAL STUDIO CODE & TOMCAT SETUP
===========================================================

1. EXTRACT & OPEN IN VS CODE
   - Extract `SubSyncWeb-VSCode.zip` to a folder without spaces, e.g. `C:\SubSyncWeb-VSCode`.
   - Open VS Code -> File -> Open Folder -> select `C:\SubSyncWeb-VSCode\SubSyncWeb-VSCode` (the folder containing `pom.xml`).

2. REQUIRED VS CODE EXTENSIONS
   - Extension Pack for Java (`vscjava.vscode-java-pack`)
   - Community Server Connectors (`redhat.vscode-community-server-connector`) — to run Apache Tomcat directly inside VS Code.

3. SETUP MYSQL DATABASE
   - Start MySQL on `localhost:3306`.
   - Run `subsync_db.sql` in MySQL Workbench or phpMyAdmin.
   - Configure the database connection before starting Tomcat with these environment variables:
     SUBSYNC_DB_URL=jdbc:mysql://localhost:3306/subsync_db
     SUBSYNC_DB_USER=root
     SUBSYNC_DB_PASSWORD=<your-mysql-password>
   - Java system properties `subsync.db.url`, `subsync.db.user`, and `subsync.db.password` are also supported.
   - For the local Tomcat scripts below, replace the placeholder in `local-tomcat-base/db-password.txt` with your local MySQL root password. This directory is ignored by Git. The app reads `conf/subsync-db.properties` from Tomcat's active `CATALINA_BASE`; its `subsync.db.password.file` entry points to this password file, so VS Code-managed Tomcat can use it too.
   - The demo administrator is `sundar@example.com` / `password123`. New passwords are salted and hashed; existing plain-text accounts are upgraded to a hash after their next successful login.

4. BUILD WAR & RUN ON TOMCAT IN VS CODE
   - Option A (Maven WAR):
     1. Open VS Code Terminal (`Ctrl + ~`) in the folder containing `pom.xml` and run:
        mvn package
     2. In the left sidebar under **SERVERS** (from Community Server Connectors), start your **Apache Tomcat** server, right-click it -> **Add Deployment** -> select `target/SubSync.war`.
   - Option B (Without Maven):
     1. Place `mysql-connector-j-8.x.x.jar` inside `src/main/webapp/WEB-INF/lib/`.
     2. Right-click the project folder or `target/SubSync.war` and deploy to Tomcat.
   - The WAR is named `SubSync.war`, so Tomcat deploys it at `/SubSync`. Open http://localhost:8080/SubSync/ in your browser.

   - Option C (Project-local Tomcat base):
     1. Build from this project folder with `mvn package`.
     2. Set `SUBSYNC_TOMCAT_HOME` if Tomcat is not installed at `C:\apache-tomcat-10.1.62\apache-tomcat-10.1.62`.
     3. Enter your MySQL root password in `local-tomcat-base/db-password.txt`. Set `SUBSYNC_DB_USER_OVERRIDE` before startup only if you use a different MySQL account.
     4. Run `./local-tomcat-base/start-tomcat.ps1`. It copies `target/SubSync.war` to this Tomcat base as `webapps/SubSync.war`, then starts Tomcat in the foreground.
     5. Open http://localhost:8080/SubSync/. Press Ctrl+C in the Tomcat terminal to stop it, or run `./local-tomcat-base/stop-tomcat.ps1` from another terminal.
     The Tomcat base lives outside Maven's `target/`, so `mvn clean` does not remove it.

5. ESEWA / KHALTI PAYMENT GATEWAY SETUP
   - Set these environment variables before starting Tomcat:
     ESEWA_ENV=sandbox
     ESEWA_PRODUCT_CODE=EPAYTEST
     ESEWA_SECRET_KEY=<your-eSewa-sandbox-secret>
     KHALTI_ENV=sandbox
     KHALTI_SECRET_KEY=<your-Khalti-sandbox-secret>
     APP_BASE_URL=http://localhost:8080/SubSync
   - eSewa sandbox currently uses EPAYTEST by default.
   - Khalti requires a sandbox secret key; the app redirects safely to configuration feedback if it is missing.
   - For production, change ESEWA_ENV and KHALTI_ENV to production and use merchant-issued credentials.
   - Never commit merchant secrets to source files or HTML.
   - The public callback URL must be HTTPS and externally reachable for real gateway testing.
   - Gateway configuration can also be loaded from `<Tomcat CATALINA_BASE>/conf/subsync-gateway.properties`.
     - eSewa sandbox uses product code `EPAYTEST` and its documented test signing key; these are already configured in the provided local Tomcat template.
     - Khalti does not publish a universal sandbox secret key. Create a sandbox merchant at https://develop-admin.khalti.com/#/join/merchant and use its `live_secret_key` as `khalti.secret.key` in the Tomcat gateway properties file.
     - Khalti sandbox test payer credentials are listed in the official docs: https://docs.khalti.com/khalti-epayment/.
     - Localhost callbacks are suitable only for local browser-driven sandbox tests; production payments need a public HTTPS return URL and merchant credentials.

6. AUTOMATIC EMAIL REMINDER SETUP
   - Set these environment variables before starting Tomcat:
     SMTP_USERNAME=<gmail-address>
     SMTP_APP_PASSWORD=<gmail-app-password>
     SMTP_HOST=smtp.gmail.com
     SMTP_PORT=587
     APP_BASE_URL=http://localhost:8080/SubSync
     EMAIL_MANUAL_TRIGGER_ENABLED=true
     SMTP_SSL=false
     SMTP_FROM=<verified-sender-address>
     SMTP_FROM_NAME=SubSync
     SMTP_CONNECTION_TIMEOUT=10000
     SMTP_READ_TIMEOUT=10000
   - For Gmail, enable 2-Step Verification and create a 16-character App Password at https://myaccount.google.com/apppasswords.
     - Use the Gmail address for SMTP_USERNAME and the App Password for SMTP_APP_PASSWORD. Do not use your normal Gmail password.
     - Restart Tomcat after changing environment variables.
     - Log in, open the dashboard, and click **Send test email**. The test is sent to the email address registered for the current account.
   - Do not place SMTP credentials in HTML, JavaScript, source files or web.xml.
   - The app starts a daily reminder job for 8:00 AM Asia/Kathmandu.
   - Development trigger: POST http://localhost:8080/SubSync/EmailReminderTriggerServlet
   - The trigger is available only to an authenticated ADMIN account and only while EMAIL_MANUAL_TRIGGER_ENABLED=true.
   - notification_history prevents duplicate successful reminders for the same user, subscription, reminder type and due date.
   - App-only alternative: create <Tomcat active CATALINA_BASE>/conf/subsync-smtp.properties:
     smtp.username=<gmail-address>
     smtp.app.password=<gmail-app-password>
     smtp.host=smtp.gmail.com
     smtp.port=587
     smtp.ssl=false
     smtp.from=<gmail-address>
     smtp.from.name=SubSync
   - Restrict access to the properties file using your operating system permissions. It should not be committed to Git.
