# Notification Scraper Web (Render-Ready)

Live web dashboard for **Notification Scraper** Android app. Receives notifications over HTTP POST and displays them in real time (with a dedicated **WhatsApp** filter tab and **All Apps** tab) using Socket.IO.

## 1. Run Locally (with your PC IP)
```bash
npm install
npm start
```
Find your PC's local IP (e.g. `192.168.1.10`) and enter `http://192.168.1.10:3000` in the Android app's **Server URL / IP** field.
Open `http://localhost:3000` in your browser.

## 2. Deploy on Render
1. Push `NotificationScraper-web/` to a GitHub repository.
2. On [Render](https://render.com), create a **New Web Service** connected to that repo.
3. Build Command: `npm install`
4. Start Command: `npm start`
5. Copy your Render URL (e.g. `https://your-app.onrender.com`) and paste it into the Android app's **Server URL / IP** field.
