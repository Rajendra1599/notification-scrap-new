const express = require('express');
const http = require('http');
const { Server } = require('socket.io');
const cors = require('cors');
const path = require('path');

const app = express();
const server = http.createServer(app);
const io = new Server(server, {
  cors: {
    origin: '*',
    methods: ['GET', 'POST', 'DELETE']
  }
});

const PORT = process.env.PORT || 3000;
const MAX_ITEMS = 500;

app.use(cors());
app.use(express.json({ limit: '2mb' }));
app.use(express.static(path.join(__dirname, 'public')));

// In-memory store (newest first)
const notifications = [];

function isWhatsAppPackage(pkg) {
  return pkg === 'com.whatsapp' || pkg === 'com.whatsapp.w4b';
}

app.get('/api/health', (req, res) => {
  res.json({
    ok: true,
    service: 'Notification Scraper Web',
    totalNotifications: notifications.length,
    connectedBrowsers: io.engine.clientsCount,
    timestamp: Date.now()
  });
});

app.get('/api/notifications', (req, res) => {
  const whatsappOnly = req.query.whatsappOnly === 'true';
  const search = (req.query.search || '').toString().trim().toLowerCase();

  let result = notifications;
  if (whatsappOnly) {
    result = result.filter((n) => isWhatsAppPackage(n.packageName));
  }
  if (search) {
    result = result.filter((n) =>
      (n.title || '').toLowerCase().includes(search) ||
      (n.text || '').toLowerCase().includes(search) ||
      (n.bigText || '').toLowerCase().includes(search) ||
      (n.appName || '').toLowerCase().includes(search) ||
      (n.packageName || '').toLowerCase().includes(search)
    );
  }

  res.json({
    ok: true,
    count: result.length,
    notifications: result
  });
});

app.post('/api/notifications', (req, res) => {
  const body = req.body || {};

  // Handle test ping from app
  if (body.event === 'scraper_ping') {
    return res.json({ ok: true, message: 'Pong from Notification Scraper Web!' });
  }

  const incomingTitle = (body.title || '(No Title)').trim();
  const incomingText = (body.text || '').trim();
  const incomingBigText = body.bigText ? String(body.bigText).trim() : null;
  const incomingPkg = body.packageName || 'unknown';
  const incomingPostTime = Number(body.postTime) || Date.now();

  // Deduplicate identical notifications arriving within 5 seconds (e.g. WhatsApp summary + individual alert)
  const now = Date.now();
  const isDuplicate = notifications.slice(0, 20).some((existing) => {
    const withinWindow = Math.abs(now - existing.receivedAt) < 5000;
    const sameContent =
      existing.packageName === incomingPkg &&
      existing.title === incomingTitle &&
      (existing.text === incomingText || (incomingBigText && existing.bigText === incomingBigText));
    return withinWindow && sameContent;
  });

  if (isDuplicate) {
    return res.status(200).json({ ok: true, deduplicated: true });
  }

  const entry = {
    id: `${now}_${Math.random().toString(36).slice(2, 8)}`,
    notificationKey: body.notificationKey || '',
    sbnId: body.sbnId ?? 0,
    packageName: incomingPkg,
    appName: body.appName || incomingPkg || 'Unknown App',
    title: incomingTitle,
    text: incomingText,
    bigText: incomingBigText,
    subText: body.subText || null,
    summaryText: body.summaryText || null,
    category: body.category || null,
    channelId: body.channelId || null,
    groupKey: body.groupKey || null,
    isOngoing: Boolean(body.isOngoing),
    isClearable: body.isClearable !== undefined ? Boolean(body.isClearable) : true,
    postTime: incomingPostTime,
    receivedAt: now,
    isWhatsApp: isWhatsAppPackage(incomingPkg),
    extras: body.extras || {}
  };

  notifications.unshift(entry);
  if (notifications.length > MAX_ITEMS) {
    notifications.length = MAX_ITEMS;
  }

  io.emit('new_notification', entry);

  res.status(201).json({
    ok: true,
    id: entry.id
  });
});

app.delete('/api/notifications', (req, res) => {
  notifications.length = 0;
  io.emit('cleared');
  res.json({ ok: true, message: 'All notifications cleared' });
});

io.on('connection', (socket) => {
  socket.emit('init_notifications', notifications);
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`Notification Scraper Web running on http://0.0.0.0:${PORT}`);
});
