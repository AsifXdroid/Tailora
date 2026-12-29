// All tweaks to the web page live here. It runs before the page's own scripts and is
// injected only on the saved computer's address. When it cannot find what it needs it
// does nothing, so the page works exactly as usual.
(() => {
  'use strict';
  if (window.top !== window || window.__shell) return;

  // Read-only stats: remember the WebRTC connection the page created most recently,
  // without changing any of its behaviour.
  const Native = window.RTCPeerConnection;
  let current = null;
  let previous = null;
  let report = { state: 'none' };

  if (typeof Native === 'function') {
    window.RTCPeerConnection = new Proxy(Native, {
      construct(target, args, newTarget) {
        const pc = Reflect.construct(target, args, newTarget);
        current = pc;
        previous = null;
        return pc;
      },
    });
  }

  const delta = (now, before, key) => (now[key] ?? 0) - (before?.[key] ?? 0);

  // Without camera permission the browser will not tell the page which decoder is really
  // used, so ask whether this kind of video can be decoded power-efficiently.
  const hardwareCache = new Map();
  async function isHardware(codec, video) {
    const { frameWidth: width, frameHeight: height } = video;
    if (!width || !height || !navigator.mediaCapabilities) return null;
    const contentType = codec.mimeType + (codec.sdpFmtpLine ? ';' + codec.sdpFmtpLine : '');
    const key = `${contentType} ${width}x${height}`;
    if (!hardwareCache.has(key)) {
      const info = await navigator.mediaCapabilities
        .decodingInfo({ type: 'webrtc', video: { contentType, width, height, framerate: 60, bitrate: 20e6 } })
        .catch(() => null);
      hardwareCache.set(key, info ? info.supported && info.powerEfficient : null);
    }
    return hardwareCache.get(key);
  }

  async function sample() {
    const pc = current;
    if (!pc) return;
    const stats = await pc.getStats();
    if (pc !== current) return;
    let video, pair;
    for (const s of stats.values()) {
      if (s.type === 'inbound-rtp' && s.kind === 'video') video = s;
      if (s.type === 'candidate-pair' && s.nominated && s.state === 'succeeded') pair = s;
    }
    if (!video) {
      report = { state: pc.connectionState };
      return;
    }
    const before = previous?.id === video.id ? previous : null;
    previous = video;
    const frames = delta(video, before, 'framesDecoded');
    const emitted = delta(video, before, 'jitterBufferEmittedCount');
    const seconds = before ? (video.timestamp - before.timestamp) / 1000 : 0;
    const perItemMs = (key, count) => (count > 0 ? (delta(video, before, key) / count) * 1000 : null);
    const codec = stats.get(video.codecId);
    const next = {
      state: pc.connectionState,
      codec: codec?.mimeType ?? null,
      fmtp: codec?.sdpFmtpLine ?? null,
      hardware: codec ? await isHardware(codec, video) : null,
      width: video.frameWidth ?? null,
      height: video.frameHeight ?? null,
      fps: video.framesPerSecond ?? null,
      mbps: seconds > 0 ? (delta(video, before, 'bytesReceived') * 8) / seconds / 1e6 : null,
      rttMs: pair?.currentRoundTripTime != null ? pair.currentRoundTripTime * 1000 : null,
      bufferMs: perItemMs('jitterBufferDelay', emitted),
      decodeMs: perItemMs('totalDecodeTime', frames),
      lost: video.packetsLost ?? null,
      dropped: video.framesDropped ?? null,
    };
    if (pc === current) report = next;
  }

  const canReceiveHevc = () => {
    try {
      return window.RTCRtpReceiver
        ? RTCRtpReceiver.getCapabilities('video').codecs.some((c) => /h265/i.test(c.mimeType))
        : null;
    } catch {
      return null;
    }
  };

  // The app calls this once per second: return the previous result and start the next sample.
  const read = () => {
    sample().catch(() => {});
    return { ...report, webrtc: typeof Native === 'function', hevcSupported: canReceiveHevc() };
  };

  // Thumbnail for the device list: scale the current frame down to JPEG. Null when there
  // is no picture yet.
  const thumbnail = () => {
    try {
      const video = document.querySelector('video#screen') ?? document.querySelector('video');
      if (!video || video.readyState < 2 || !video.videoWidth) return null;
      const canvas = document.createElement('canvas');
      canvas.width = 480;
      canvas.height = Math.max(1, Math.round((480 * video.videoHeight) / video.videoWidth));
      canvas.getContext('2d').drawImage(video, 0, 0, canvas.width, canvas.height);
      return canvas.toDataURL('image/jpeg', 0.75);
    } catch {
      return null;
    }
  };
  Object.defineProperty(window, '__shell', { value: Object.freeze({ read, thumbnail }) });
})();
