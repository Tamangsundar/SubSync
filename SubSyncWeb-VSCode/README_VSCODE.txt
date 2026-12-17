SUBSYNC WEB APPLICATION - VISUAL STUDIO CODE & TOMCAT SETUP
===========================================================

1. EXTRACT & OPEN IN VS CODE
   - Extract `SubSyncWeb-VSCode.zip` to a folder without spaces, e.g. `C:\SubSyncWeb-VSCode`.
   - Open VS Code -> File -> Open Folder -> select `C:\SubSyncWeb-VSCode`.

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
   - The demo administrator is `sundar@example.com` / `password123`. New passwords are salted and hashed; existing plain-text accounts are upgraded to a hash after their next successful login.

4. BUILD WAR & RUN ON TOMCAT IN VS CODE
   - Option A (Maven WAR):
     1. Open VS Code Terminal (`Ctrl + ~`) and run:
        mvn clean package
     2. In the left sidebar under **SERVERS** (from Community Server Connectors), start your **Apache Tomcat** server, right-click it -> **Add Deployment** -> select `target/SubSyncWeb.war`.
   - Option B (Without Maven):
     1. Place `mysql-connector-j-8.x.x.jar` inside `src/main/webapp/WEB-INF/lib/`.
     2. Right-click the project folder or `target/SubSyncWeb.war` and deploy to Tomcat.
   - Open http://localhost:8080/SubSyncWeb/ in your browser.

5. ESEWA / KHALTI PAYMENT GATEWAY SETUP
   - Set these environment variables before starting Tomcat:
     ESEWA_ENV=sandbox
     ESEWA_PRODUCT_CODE=EPAYTEST
     ESEWA_SECRET_KEY=<your-eSewa-sandbox-secret>
     KHALTI_ENV=sandbox
     KHALTI_SECRET_KEY=<your-Khalti-sandbox-secret>
     APP_BASE_URL=http://localhost:8080/SubSyncWeb
   - eSewa sandbox currently uses EPAYTEST by default.
   - Khalti requires a sandbox secret key; the app redirects safely to configuration feedback if it is missing.
   - For production, change ESEWA_ENV and KHALTI_ENV to production and use merchant-issued credentials.
   - Never commit merchant secrets to source files or HTML.
   - The public callback URL must be HTTPS and externally reachable for real gateway testing.

6. AUTOMATIC EMAIL REMINDER SETUP
   - Set these environment variables before starting Tomcat:
     SMTP_USERNAME=<gmail-address>
     SMTP_APP_PASSWORD=<gmail-app-password>
     SMTP_HOST=smtp.gmail.com
     SMTP_PORT=587
     APP_BASE_URL=http://localhost:8080/SubSyncWeb
     EMAIL_MANUAL_TRIGGER_ENABLED=true
     SMTP_SSL=false
     SMTP_FROM=<verified-sender-address>
     SMTP_FROM_NAME=SubSync
     SMTP_CONNECTION_TIMEOUT=10000
     SMTP_READ_TIMEOUT=10000
   - Create a Gmail App Password instead of using the normal account password.
   - Do not place SMTP credentials in HTML, JavaScript, source files or web.xml.
   - The app starts a daily reminder job for 8:00 AM Asia/Kathmandu.
   - Development trigger: POST http://localhost:8080/SubSyncWeb/EmailReminderTriggerServlet
   - The trigger is available only to an authenticated ADMIN account and only while EMAIL_MANUAL_TRIGGER_ENABLED=true.
   - notification_history prevents duplicate successful reminders for the same user, subscription, reminder type and due date.
