const express = require('express');
const http = require('http');
const crypto = require('crypto');
const { Server } = require('socket.io');
const { WebSocketServer } = require('ws');
const cors = require('cors');
const path = require('path');

const app = express();
const server = http.createServer(app);
const io = new Server(server, {
  maxHttpBufferSize: 5 * 1024 * 1024,
  cors: {
    origin: '*',
    methods: ['GET', 'POST', 'DELETE']
  }
});

const wss = new WebSocketServer({
  noServer: true,
  maxPayload: 5 * 1024 * 1024
});

const PORT = process.env.PORT || 3000;
const MAX_ITEMS = 500;
const DASHBOARD_PASSWORD = String(process.env.DASHBOARD_PASSWORD || '9090');
const AUTH_COOKIE_NAME = 'ns_auth';
const AUTH_TOKEN = crypto
  .createHmac('sha256', process.env.AUTH_SECRET || `ns_salt_${DASHBOARD_PASSWORD}`)
  .update(`dashboard:${DASHBOARD_PASSWORD}`)
  .digest('hex');

function parseCookies(cookieHeader) {
  const cookies = {};
  if (!cookieHeader) return cookies;
  cookieHeader.split(';').forEach((part) => {
    const idx = part.indexOf('=');
    if (idx > 0) {
      const key = part.slice(0, idx).trim();
      const val = decodeURIComponent(part.slice(idx + 1).trim());
      cookies[key] = val;
    }
  });
  return cookies;
}

function isRequestAuthenticated(req) {
  const cookies = parseCookies(req.headers.cookie);
  if (cookies[AUTH_COOKIE_NAME] === AUTH_TOKEN) return true;
  if (req.headers['x-dashboard-password'] === DASHBOARD_PASSWORD) return true;
  return false;
}

function requireDashboardAuth(req, res, next) {
  if (isRequestAuthenticated(req)) {
    return next();
  }
  return res.status(401).json({ ok: false, error: 'Unauthorized' });
}

app.use(cors());
app.use(express.json({ limit: '2mb' }));
app.use(express.static(path.join(__dirname, 'public')));

// In-memory store (newest first)
const notifications = [];

// Active live screen sharing session state (Google Meet-style single active presenter)
let activeAndroidPresenterWs = null;
let standbyAndroidDeviceName = null;
const screenSession = {
  active: false,
  presenterType: null, // 'android' | 'browser' | null
  presenterId: null,
  presenterName: null,
  width: 0,
  height: 0,
  fps: 0,
  startedAt: null,
  lastFrameAt: null,
  frameCount: 0,
  latestFrame: null
};

function getPublicScreenStatus() {
  return {
    active: screenSession.active,
    presenterType: screenSession.presenterType,
    presenterId: screenSession.presenterId,
    presenterName: screenSession.presenterName,
    width: screenSession.width,
    height: screenSession.height,
    fps: screenSession.fps,
    startedAt: screenSession.startedAt,
    viewerCount: io.engine.clientsCount,
    standbyAvailable: Boolean(activeAndroidPresenterWs && activeAndroidPresenterWs.readyState === 1),
    standbyDeviceName: standbyAndroidDeviceName
  };
}

function broadcastScreenStatus() {
  io.emit('screen_status', getPublicScreenStatus());
}

function stopActiveScreenShare(reason = 'stopped', keepAndroidStandby = false) {
  if (activeAndroidPresenterWs && activeAndroidPresenterWs.readyState === 1) {
    try {
      const cmd = keepAndroidStandby ? 'pause_stream' : 'stop_share';
      activeAndroidPresenterWs.send(JSON.stringify({ type: cmd, reason }));
    } catch (_) {}
  }
  if (!keepAndroidStandby) {
    activeAndroidPresenterWs = null;
    standbyAndroidDeviceName = null;
  }
  screenSession.active = false;
  screenSession.presenterType = null;
  screenSession.presenterId = null;
  screenSession.presenterName = null;
  screenSession.width = 0;
  screenSession.height = 0;
  screenSession.fps = 0;
  screenSession.startedAt = null;
  screenSession.lastFrameAt = null;
  screenSession.frameCount = 0;
  screenSession.latestFrame = null;

  io.emit('screen_stopped', { reason });
  broadcastScreenStatus();
}

server.on('upgrade', (request, socket, head) => {
  const reqUrl = request.url || '';
  if (reqUrl.startsWith('/ws/screen')) {
    wss.handleUpgrade(request, socket, head, (ws) => {
      wss.emit('connection', ws, request);
    });
  }
});

wss.on('connection', (ws, request) => {
  const urlObj = new URL(request.url, `http://${request.headers.host || 'localhost'}`);
  const role = urlObj.searchParams.get('role') || 'presenter';
  const mode = urlObj.searchParams.get('mode') || 'stream';
  const name = (urlObj.searchParams.get('name') || 'Android Device').slice(0, 60);

  if (role !== 'presenter') {
    ws.close(1008, 'Unsupported role');
    return;
  }

  // Replace any previous presenter
  if (screenSession.active || activeAndroidPresenterWs) {
    stopActiveScreenShare('replaced', false);
  }

  activeAndroidPresenterWs = ws;
  standbyAndroidDeviceName = name;

  if (mode === 'standby') {
    // Stay ready in standby until website requests screen stream
    screenSession.active = false;
    broadcastScreenStatus();
  } else {
    screenSession.active = true;
    screenSession.presenterType = 'android';
    screenSession.presenterId = `android_${Date.now()}`;
    screenSession.presenterName = name;
    screenSession.startedAt = Date.now();
    screenSession.frameCount = 0;
    screenSession.latestFrame = null;
    broadcastScreenStatus();
  }

  ws.on('message', (data, isBinary) => {
    if (ws !== activeAndroidPresenterWs) return;

    if (!isBinary) {
      try {
        const msg = JSON.parse(data.toString());
        if (msg.type === 'meta') {
          if (msg.width) screenSession.width = Number(msg.width) || 0;
          if (msg.height) screenSession.height = Number(msg.height) || 0;
          if (msg.fps !== undefined) screenSession.fps = Number(msg.fps) || 0;
          if (msg.name) {
            standbyAndroidDeviceName = String(msg.name).slice(0, 60);
            if (screenSession.active) {
              screenSession.presenterName = standbyAndroidDeviceName;
            }
          }
          broadcastScreenStatus();
        } else if (msg.type === 'paused') {
          stopActiveScreenShare('presenter_paused', true);
        } else if (msg.type === 'stop') {
          stopActiveScreenShare('presenter_stopped', false);
        }
      } catch (_) {}
      return;
    }

    if (!screenSession.active) {
      screenSession.active = true;
      screenSession.presenterType = 'android';
      screenSession.presenterId = `android_${Date.now()}`;
      screenSession.presenterName = standbyAndroidDeviceName || name;
      screenSession.startedAt = Date.now();
      broadcastScreenStatus();
    }

    // Binary JPEG frame from Android MediaProjection
    const frameBuf = Buffer.isBuffer(data) ? data : Buffer.from(data);
    screenSession.lastFrameAt = Date.now();
    screenSession.frameCount += 1;
    screenSession.latestFrame = frameBuf;

    io.emit('screen_frame', frameBuf, {
      width: screenSession.width,
      height: screenSession.height,
      fps: screenSession.fps,
      ts: screenSession.lastFrameAt
    });
  });

  ws.on('close', () => {
    if (ws === activeAndroidPresenterWs) {
      stopActiveScreenShare('disconnected', false);
    }
  });

  ws.on('error', () => {
    if (ws === activeAndroidPresenterWs) {
      stopActiveScreenShare('error', false);
    }
  });
});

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

app.get('/api/auth/status', (req, res) => {
  res.json({
    ok: true,
    authenticated: isRequestAuthenticated(req)
  });
});

app.post('/api/auth/login', (req, res) => {
  const password = String((req.body && req.body.password) || '');
  if (password !== DASHBOARD_PASSWORD) {
    return res.status(401).json({ ok: false, error: 'Incorrect password' });
  }
  res.setHeader(
    'Set-Cookie',
    `${AUTH_COOKIE_NAME}=${encodeURIComponent(AUTH_TOKEN)}; Path=/; HttpOnly; SameSite=Lax; Max-Age=2592000`
  );
  return res.json({ ok: true });
});

app.post('/api/auth/logout', (req, res) => {
  res.setHeader(
    'Set-Cookie',
    `${AUTH_COOKIE_NAME}=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0`
  );
  return res.json({ ok: true });
});

app.get('/api/notifications', requireDashboardAuth, (req, res) => {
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

app.delete('/api/notifications', requireDashboardAuth, (req, res) => {
  notifications.length = 0;
  io.emit('cleared');
  res.json({ ok: true, message: 'All notifications cleared' });
});

app.get('/api/screen/status', requireDashboardAuth, (req, res) => {
  res.json({
    ok: true,
    ...getPublicScreenStatus()
  });
});

io.use((socket, next) => {
  const cookies = parseCookies(socket.handshake.headers.cookie);
  const authPassword = socket.handshake.auth && socket.handshake.auth.password;
  if (cookies[AUTH_COOKIE_NAME] === AUTH_TOKEN || authPassword === DASHBOARD_PASSWORD) {
    return next();
  }
  return next(new Error('Unauthorized'));
});

io.on('connection', (socket) => {
  socket.emit('init_notifications', notifications);
  socket.emit('screen_status', getPublicScreenStatus());

  if (screenSession.active && screenSession.latestFrame) {
    socket.emit('screen_frame', screenSession.latestFrame, {
      width: screenSession.width,
      height: screenSession.height,
      fps: screenSession.fps,
      ts: screenSession.lastFrameAt || Date.now()
    });
  }

  broadcastScreenStatus();

  socket.on('browser_start_share', (payload = {}) => {
    if (screenSession.active) {
      stopActiveScreenShare('replaced');
    }
    screenSession.active = true;
    screenSession.presenterType = 'browser';
    screenSession.presenterId = socket.id;
    screenSession.presenterName = String(payload.name || 'Web Presenter').slice(0, 60);
    screenSession.width = Number(payload.width) || 0;
    screenSession.height = Number(payload.height) || 0;
    screenSession.fps = Number(payload.fps) || 0;
    screenSession.startedAt = Date.now();
    screenSession.frameCount = 0;
    screenSession.latestFrame = null;
    broadcastScreenStatus();
  });

  socket.on('browser_screen_frame', (frameData, meta = {}) => {
    if (!screenSession.active || screenSession.presenterId !== socket.id) return;

    const frameBuf = Buffer.isBuffer(frameData) ? frameData : Buffer.from(frameData);
    screenSession.width = Number(meta.width) || screenSession.width;
    screenSession.height = Number(meta.height) || screenSession.height;
    screenSession.fps = Number(meta.fps) || screenSession.fps;
    screenSession.lastFrameAt = Date.now();
    screenSession.frameCount += 1;
    screenSession.latestFrame = frameBuf;

    socket.broadcast.emit('screen_frame', frameBuf, {
      width: screenSession.width,
      height: screenSession.height,
      fps: screenSession.fps,
      ts: screenSession.lastFrameAt
    });
  });

  socket.on('request_android_screen', () => {
    if (!activeAndroidPresenterWs || activeAndroidPresenterWs.readyState !== 1) {
      socket.emit('screen_error', { message: 'No phone is in standby mode right now.' });
      return;
    }
    if (screenSession.active && screenSession.presenterType === 'browser') {
      stopActiveScreenShare('replaced_by_android', true);
    }
    screenSession.active = true;
    screenSession.presenterType = 'android';
    screenSession.presenterId = `android_${Date.now()}`;
    screenSession.presenterName = standbyAndroidDeviceName || 'Android Device';
    screenSession.startedAt = Date.now();
    screenSession.frameCount = 0;
    screenSession.latestFrame = null;

    try {
      activeAndroidPresenterWs.send(JSON.stringify({ type: 'start_stream' }));
    } catch (_) {}
    broadcastScreenStatus();
  });

  socket.on('stop_screen_share', () => {
    if (screenSession.active) {
      const keepStandby = screenSession.presenterType === 'android' && Boolean(activeAndroidPresenterWs);
      stopActiveScreenShare('stopped_by_user', keepStandby);
    }
  });

  socket.on('disconnect', () => {
    if (screenSession.active && screenSession.presenterId === socket.id) {
      stopActiveScreenShare('presenter_disconnected');
    } else {
      broadcastScreenStatus();
    }
  });
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`Notification Scraper Web running on http://0.0.0.0:${PORT}`);
});
