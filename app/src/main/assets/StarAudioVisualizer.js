/**
 * StarAudioVisualizer.js
 * 48柱真实频谱 + 三频异色五级星光 + 先高弹(可弹出画布)再花瓣飘落缩小消失
 * 无测试UI，透明叠加层，App可直接传入48段频谱或 AnalyserNode
 */
(function (global) {
  'use strict';

  const DEFAULT_CONFIG = {
    // 顶部透明出血区（逻辑像素）。要弹出原卡片画布，需大于 0。
    // 原卡片逻辑尺寸为 1000×1000；总逻辑高度 = 1000 + bleedTop。
    bleedTop: 220,
    // 画布顶部到卡片顶边的逻辑距离（默认等于 bleedTop）
    cardTopOffset: null,

    // 是否绘制卡片深色背景/内框（App叠加到封面/人物图上时应保持 false）
    drawCardBg: false,
    drawFrame: false,
    // 是否用画布内圆角裁剪卡片内容（弹星在裁剪外绘制，仍可飞出）
    clipCardContent: true,

    // 是否允许星光弹出原卡片画布顶部
    allowPopOutCanvas: true,
    popOutMinLevel: 4,      // 达到几级开始弹出去
    popOutDistLv4: 70,      // Lv4 顶点超过卡片顶边多少逻辑像素
    popOutDistLv5: 190,     // Lv5 顶点超过卡片顶边多少逻辑像素

    // 整体灵敏度（0.6 ~ 1.6）
    sensitivity: 1.0,

    // 同屏星光上限（含待生成伴星）
    maxStars: 46,

    // 页面切后台自动暂停
    autoPauseOnHidden: true,

    // 是否把 Analyser 连接到 destination（App已有播放链路时应为 false）
    connectAnalyserToDestination: false
  };

  const BARS = 48;
  const LOGIC_W = 1000;
  const CARD_H = 1000;
  const BASE_Y_IN_CARD = 925;
  const START_X = 88;
  const TOTAL_W = 844;
  const STEP = TOTAL_W / BARS;
  const BAR_W = 8.6;
  const MAX_H = 420; // 0.3.212回退0.3.210高度(211太高)
  const MIN_H = 44;
  const IDLE_MIN_H = 66; // 无数据/静默时可见底座(修复文档)
  const BOTTOM_SCRIM_ALPHA = 0.22;
  const INNER_TOP_IN_CARD = 62;
  const MIN_VERTEX_Y = 10;

  // 低 / 中 / 高 频段（高音扩到 47，但 46~47 限制小星）
  const BANDS = [
    { name: 'low',  start: 0,  end: 13, color: '#39F3FF' },
    { name: 'mid',  start: 14, end: 29, color: '#B27CFF' },
    { name: 'high', start: 30, end: 47, color: '#FF69D8' }
  ];

  // 五级星光配置
  const LEVEL_CFG = {
    1: { size: [20, 26], rise: [60, 95],   grav: 520, comp: [0, 0], life: [1.7, 2.2], sway: [8, 14],  haloMul: 1.45, rayMul: 1.00, hold: 0.30 },
    2: { size: [29, 37], rise: [130, 190], grav: 500, comp: [0, 1], life: [2.0, 2.6], sway: [11, 18], haloMul: 1.65, rayMul: 1.06, hold: 0.32 },
    3: { size: [40, 50], rise: [240, 330], grav: 480, comp: [1, 2], life: [2.3, 3.0], sway: [14, 22], haloMul: 1.85, rayMul: 1.12, hold: 0.34 },
    4: { size: [54, 68], rise: [430, 560], grav: 470, comp: [2, 2], life: [2.6, 3.4], sway: [16, 26], haloMul: 2.10, rayMul: 1.20, hold: 0.38 },
    5: { size: [74, 92], rise: [620, 780], grav: 460, comp: [3, 3], life: [3.0, 3.8], sway: [18, 30], haloMul: 2.40, rayMul: 1.32, hold: 0.42 }
  };

  const F_MIN = 40;
  const F_MAX = 16000;
  const FFT_SIZE = 2048;

  // ---------- 工具 ----------
  function clamp(v, a, b) { return Math.max(a, Math.min(b, v)); }
  function hexToRgb(hex) {
    return [
      parseInt(hex.slice(1, 3), 16),
      parseInt(hex.slice(3, 5), 16),
      parseInt(hex.slice(5, 7), 16)
    ];
  }
  function rgbaStr(hex, a) {
    const c = hexToRgb(hex);
    return `rgba(${c[0]},${c[1]},${c[2]},${a})`;
  }
  function rand(min, max) { return min + Math.random() * (max - min); }

  const COLOR_DEFS = {
    low:     { color: '#39F3FF', bright: '#B8FBFF' },
    lowMid:  { color: '#6FBFFF', bright: '#D4F3FF' },
    mid:     { color: '#B27CFF', bright: '#E4CCFF' },
    midHigh: { color: '#D86CFF', bright: '#F1D4FF' },
    high:    { color: '#FF69D8', bright: '#FFD0F4' },
    ultra:   { color: '#FF86E8', bright: '#FFE2F8' }
  };

  // ---------- 精灵预渲染（性能优化） ----------
  function drawCrossRays(g, len, rootRatio, color, alpha, ox, oy, rot) {
    g.save();
    g.translate(ox, oy);
    g.rotate(rot || 0);
    g.globalAlpha = alpha;
    g.fillStyle = color;
    for (let k = 0; k < 2; k++) {
      g.rotate(k * Math.PI / 2);
      g.beginPath();
      g.moveTo(0, -len);
      g.lineTo(len * rootRatio, 0);
      g.lineTo(0, len);
      g.lineTo(-len * rootRatio, 0);
      g.closePath();
      g.fill();
    }
    g.restore();
  }

  function createRaySprite(colorHex) {
    const size = 256;
    const cv = document.createElement('canvas');
    cv.width = cv.height = size;
    const g = cv.getContext('2d');
    const cx = size / 2, cy = size / 2, R = 92;
    g.globalCompositeOperation = 'lighter';

    const halo = g.createRadialGradient(cx, cy, 0, cx, cy, R * 1.4);
    halo.addColorStop(0, rgbaStr(colorHex, 0.50));
    halo.addColorStop(0.35, rgbaStr(colorHex, 0.20));
    halo.addColorStop(1, rgbaStr(colorHex, 0));
    g.fillStyle = halo;
    g.beginPath(); g.arc(cx, cy, R * 1.4, 0, Math.PI * 2); g.fill();

    g.save();
    g.translate(cx, cy);
    drawCrossRays(g, R * 1.03, 0.078, '#66F0FF', 0.26, -1.8, 0, 0.014);
    drawCrossRays(g, R * 1.03, 0.078, '#FF6BEC', 0.24, 1.8, 0, -0.014);
    g.restore();

    g.save();
    g.translate(cx, cy);
    g.rotate(Math.PI / 4);
    g.fillStyle = rgbaStr(colorHex, 0.40);
    for (let k = 0; k < 2; k++) {
      g.rotate(k * Math.PI / 2);
      g.beginPath();
      g.moveTo(0, -R * 0.40);
      g.lineTo(R * 0.075, 0);
      g.lineTo(0, R * 0.40);
      g.lineTo(-R * 0.075, 0);
      g.closePath();
      g.fill();
    }
    g.restore();

    g.save();
    g.translate(cx, cy);
    drawCrossRays(g, R, 0.088, colorHex, 0.96, 0, 0, 0);
    drawCrossRays(g, R * 0.78, 0.043, '#FFFFFF', 0.95, 0, 0, 0);
    g.restore();
    return cv;
  }

  function createCoreSprite(brightHex, colorHex) {
    const size = 128;
    const cv = document.createElement('canvas');
    cv.width = cv.height = size;
    const g = cv.getContext('2d');
    const c = size / 2;
    const grad = g.createRadialGradient(c, c, 0, c, c, 60);
    grad.addColorStop(0, 'rgba(255,255,255,1)');
    grad.addColorStop(0.28, rgbaStr(brightHex, 0.92));
    grad.addColorStop(0.56, rgbaStr(colorHex, 0.55));
    grad.addColorStop(1, rgbaStr(colorHex, 0));
    g.fillStyle = grad;
    g.beginPath(); g.arc(c, c, 60, 0, Math.PI * 2); g.fill();
    return cv;
  }

  function createHaloSprite(colorHex) {
    const size = 128;
    const cv = document.createElement('canvas');
    cv.width = cv.height = size;
    const g = cv.getContext('2d');
    const c = size / 2;
    const grad = g.createRadialGradient(c, c, 0, c, c, 62);
    grad.addColorStop(0, rgbaStr(colorHex, 0.72));
    grad.addColorStop(0.32, rgbaStr(colorHex, 0.30));
    grad.addColorStop(1, rgbaStr(colorHex, 0));
    g.fillStyle = grad;
    g.beginPath(); g.arc(c, c, 62, 0, Math.PI * 2); g.fill();
    return cv;
  }

  function createDotSprite(colorHex) {
    const size = 32;
    const cv = document.createElement('canvas');
    cv.width = cv.height = size;
    const g = cv.getContext('2d');
    const c = size / 2;
    const grad = g.createRadialGradient(c, c, 0, c, c, 15);
    grad.addColorStop(0, 'rgba(255,255,255,0.95)');
    grad.addColorStop(0.36, rgbaStr(colorHex, 0.68));
    grad.addColorStop(1, rgbaStr(colorHex, 0));
    g.fillStyle = grad;
    g.beginPath(); g.arc(c, c, 15, 0, Math.PI * 2); g.fill();
    return cv;
  }

  const SPRITES = (function buildSprites() {
    const out = {};
    for (const k in COLOR_DEFS) {
      const { color, bright } = COLOR_DEFS[k];
      out[k] = {
        ray: createRaySprite(color),
        core: createCoreSprite(bright, color),
        halo: createHaloSprite(color),
        dot: createDotSprite(color)
      };
    }
    return out;
  })();

  function getColorKeyForBar(i) {
    if (i <= 12) return 'low';
    if (i === 13) return 'lowMid';
    if (i <= 28) return 'mid';
    if (i === 29) return 'midHigh';
    if (i <= 45) return 'high';
    return 'ultra';
  }

  // 柱颜色渐变
  const barColorStops = [
    [0, '#39F3FF'], [0.25, '#4FA0FF'], [0.5, '#8E6BFF'],
    [0.75, '#D95CFF'], [1, '#FF5CC0']
  ].map(([p, h]) => [p, hexToRgb(h)]);

  const barColors = (function () {
    const arr = [];
    for (let i = 0; i < BARS; i++) {
      const t = i / (BARS - 1);
      let col = [255, 92, 192];
      for (let k = 0; k < barColorStops.length - 1; k++) {
        if (t >= barColorStops[k][0] && t <= barColorStops[k + 1][0]) {
          const u = (t - barColorStops[k][0]) / (barColorStops[k + 1][0] - barColorStops[k][0]);
          const a = barColorStops[k][1], b = barColorStops[k + 1][1];
          col = [
            Math.round(a[0] + (b[0] - a[0]) * u),
            Math.round(a[1] + (b[1] - a[1]) * u),
            Math.round(a[2] + (b[2] - a[2]) * u)
          ];
          break;
        }
      }
      arr.push(`rgb(${col[0]},${col[1]},${col[2]})`);
    }
    return arr;
  })();

  class StarAudioVisualizer {
    constructor(canvas, options) {
      this.canvas = typeof canvas === 'string' ? document.querySelector(canvas) : canvas;
      if (!this.canvas) throw new Error('StarAudioVisualizer: canvas not found');

      // 透明叠加层必须 alpha:true
      this.ctx = this.canvas.getContext('2d', { alpha: true });
      this.cfg = Object.assign({}, DEFAULT_CONFIG, options || {});

      this.bleedTop = Math.max(0, this.cfg.bleedTop || 0);
      this.cardTopOffset = this.cfg.cardTopOffset == null ? this.bleedTop : this.cfg.cardTopOffset;
      this.logicH = CARD_H + this.bleedTop;
      this.baseY = this.cardTopOffset + BASE_Y_IN_CARD;
      this.innerTop = this.cardTopOffset + INNER_TOP_IN_CARD;

      // 外部 48 段频段数据
      this.inputBands = new Float32Array(BARS);
      this.lastDataAt = 0; this.hasData = false; this._resizeRetries = 0;
      this.analyser = null;
      this.freqBytes = null;
      this.binRanges = [];

      // 柱状态
      this.curH = new Float32Array(BARS).fill(MIN_H);
      this.prevH = new Float32Array(BARS).fill(MIN_H);
      this.normNow = new Float32Array(BARS);
      this.barCooldown = new Float32Array(BARS);

      // 星光状态
      this.fallingStars = [];
      this.pendingStars = [];

      // 频段调度
      this.bandCooldown = [0, 0, 0];
      this.bandPeakEma = [0.25, 0.20, 0.15];
      this.globalTriggerCooldown = 0;
      this.suppressCompanionsTimer = 0;

      // 底部动态环境光
      this.glowRGB = [150, 100, 255];
      this.glowAlpha = 0.12;

      // 运行控制
      this.running = false;
      this.pausedByHidden = false;
      this.rafId = 0;
      this.lastTime = 0;

      this._onResize = this.resize.bind(this);
      this._onVisibility = this._handleVisibility.bind(this);
      this._loop = this._loop.bind(this);

      window.addEventListener('resize', this._onResize);
      if (this.cfg.autoPauseOnHidden) {
        document.addEventListener('visibilitychange', this._onVisibility);
      }

      this.resize();
      if (typeof ResizeObserver !== 'undefined') {
        this._ro = new ResizeObserver(() => this.resize());
        this._ro.observe(this.canvas);
        if (this.canvas.parentElement) this._ro.observe(this.canvas.parentElement);
      }
    }

    getDebugInfo() {
      const rect = this.canvas.getBoundingClientRect();
      return { cssW: rect.width, cssH: rect.height, canvasW: this.canvas.width,
        canvasH: this.canvas.height, running: this.running, hasData: this.hasData,
        dataAgeMs: this.lastDataAt ? performance.now() - this.lastDataAt : -1,
        stars: this.fallingStars.length, bandsMax: Math.max.apply(null, Array.from(this.inputBands)), maxBarH: Math.max.apply(null, Array.from(this.curH)) };
    }

    // ---------- 尺寸自适应 ----------
    resize() {
      const dpr = Math.min(window.devicePixelRatio || 1, 2);
      const rect = this.canvas.getBoundingClientRect();
      // 0.3.208 cssH=0根因修复:100vh小WebView高度为0,显式按宽x逻辑比例兜底
      const cssW = rect.width || window.innerWidth || (this.canvas.parentElement && this.canvas.parentElement.clientWidth) || 1000;
      let cssH = rect.height || window.innerHeight || (this.canvas.parentElement && this.canvas.parentElement.clientHeight) || 0;
      if (!cssH || cssH < cssW * 0.5) cssH = cssW * this.logicH / LOGIC_W;
      this.canvas.style.width = cssW + 'px';
      this.canvas.style.height = cssH + 'px';

      const w = Math.max(1, Math.round(cssW * dpr));
      const h = Math.max(1, Math.round(cssH * dpr));
      if (this.canvas.width !== w || this.canvas.height !== h) {
        this.canvas.width = w;
        this.canvas.height = h;
      }
    }

    // ---------- 数据输入 ----------
    /**
     * App 传入 48 段频谱：支持 0~1 或 0~255
     */
    updateBands(arr) {
      if (!arr || !arr.length) return;
      const len = arr.length;
      for (let i = 0; i < BARS; i++) {
        // 若长度正好48直接一一对应；否则线性重采样
        const idx = len === BARS ? i : Math.min(len - 1, Math.floor(i * len / BARS));
        let v = arr[idx];
        if (v > 1) v = v / 255;
        this.inputBands[i] = clamp(v, 0, 1);
      }
      this.lastDataAt = performance.now(); this.hasData = true;
    }

    /**
     * 可选：直接绑定 Web Audio AnalyserNode
     */
    attachAnalyser(analyser) {
      this.analyser = analyser;
      if (!analyser) return;
      this.freqBytes = new Uint8Array(analyser.frequencyBinCount);
      this._buildBinRanges();
      if (this.cfg.connectAnalyserToDestination) {
        try { analyser.connect(analyser.context.destination); } catch (_) {}
      }
    }

    _buildBinRanges() {
      if (!this.analyser) return;
      const sr = this.analyser.context.sampleRate;
      const fftSize = this.analyser.fftSize || FFT_SIZE;
      const binHz = sr / fftSize;
      this.binRanges = [];
      for (let i = 0; i < BARS; i++) {
        const f0 = F_MIN * Math.pow(F_MAX / F_MIN, i / BARS);
        const f1 = F_MIN * Math.pow(F_MAX / F_MIN, (i + 1) / BARS);
        const b0 = Math.max(1, Math.floor(f0 / binHz));
        let b1 = Math.ceil(f1 / binHz);
        if (b1 < b0) b1 = b0;
        b1 = Math.min(this.freqBytes.length - 1, b1);
        this.binRanges.push([b0, b1]);
      }
    }

    _bandEnergyFromAnalyser(i) {
      const [b0, b1] = this.binRanges[i] || [1, 2];
      const count = b1 - b0 + 1;
      if (count <= 0) return 0;
      let sum = 0, max1 = 0, max2 = 0;
      for (let b = b0; b <= b1; b++) {
        const v = this.freqBytes[b];
        sum += v;
        if (v > max1) { max2 = max1; max1 = v; }
        else if (v > max2) { max2 = v; }
      }
      const avg = sum / count / 255;
      if (count <= 2) return avg;
      const topAvg = (max1 + max2) / 2 / 255;
      return avg * 0.72 + topAvg * 0.28;
    }

    // ---------- 生命周期 ----------
    start() {
      if (this.running) return;
      this.running = true;
      this.lastTime = performance.now();
      this.rafId = requestAnimationFrame(this._loop);
    }

    stop() {
      this.running = false;
      if (this.rafId) cancelAnimationFrame(this.rafId);
      this.rafId = 0;
    }

    pause() {
      this.stop();
    }

    resume() {
      this.start();
    }

    clearStars() {
      this.fallingStars.length = 0;
      this.pendingStars.length = 0;
    }

    reset() {
      this.clearStars();
      this.curH.fill(MIN_H);
      this.prevH.fill(MIN_H);
      this.barCooldown.fill(0);
      this.bandCooldown[0] = this.bandCooldown[1] = this.bandCooldown[2] = 0;
      this.globalTriggerCooldown = 0;
      this.suppressCompanionsTimer = 0;
      this.inputBands.fill(0);
    }

    setConfig(partial) {
      Object.assign(this.cfg, partial || {});
      this.bleedTop = Math.max(0, this.cfg.bleedTop || 0);
      this.cardTopOffset = this.cfg.cardTopOffset == null ? this.bleedTop : this.cfg.cardTopOffset;
      this.logicH = CARD_H + this.bleedTop;
      this.baseY = this.cardTopOffset + BASE_Y_IN_CARD;
      this.innerTop = this.cardTopOffset + INNER_TOP_IN_CARD;
      this.resize();
    }

    destroy() {
      this.stop();
      window.removeEventListener('resize', this._onResize);
      document.removeEventListener('visibilitychange', this._onVisibility);
      this.clearStars();
    }

    _handleVisibility() {
      if (document.hidden) {
        this.pausedByHidden = true;
        if (this.rafId) cancelAnimationFrame(this.rafId);
        this.rafId = 0;
      } else if (this.pausedByHidden) {
        this.pausedByHidden = false;
        if (this.running) {
          this.lastTime = performance.now();
          this.rafId = requestAnimationFrame(this._loop);
        }
      }
    }

    // ---------- 评级 ----------
    _calcLevel(climax, maxVal, rise) {
      const score = climax * 0.72 + maxVal * 0.28;
      if (score >= 0.86 && (rise > 0.055 || maxVal > 0.86)) return 5;
      if (score >= 0.74) return 4;
      if (score >= 0.60) return 3;
      if (score >= 0.48) return 2;
      return 1;
    }

    // ---------- 出星 ----------
    _emitStar(i, h, level, isCompanion, isUltra) {
      if (this.fallingStars.length + this.pendingStars.length >= this.cfg.maxStars) return;

      const effLevel = isCompanion ? Math.max(1, level - 1) : level;
      const cfg = LEVEL_CFG[effLevel];
      const colorKey = getColorKeyForBar(i);

      const x = START_X + i * STEP + STEP / 2 + (isCompanion ? (Math.random() - 0.5) * 34 : 0);
      const originTopY = this.baseY - h;

      let size = rand(cfg.size[0], cfg.size[1]);
      if (isCompanion) size *= 0.72;
      if (isUltra) size *= 0.86;

      let desiredRise = rand(cfg.rise[0], cfg.rise[1]) * (isCompanion ? 0.86 : 1);

      // 允许 Lv4/Lv5 弹出原卡片画布
      if (this.cfg.allowPopOutCanvas && effLevel >= this.cfg.popOutMinLevel && !isCompanion) {
        const popDist = effLevel >= 5 ? this.cfg.popOutDistLv5 : this.cfg.popOutDistLv4;
        const targetVertexY = this.cardTopOffset - popDist;
        desiredRise = Math.max(desiredRise, originTopY - targetVertexY);
      }

      const maxRise = Math.max(0, originTopY - MIN_VERTEX_Y); // 0.3.211柱顶近画布顶时星不冲顶
      const actualRise = Math.min(desiredRise, maxRise);

      const gravUp = cfg.grav;
      const upSpeed = Math.sqrt(2 * gravUp * actualRise);
      const life = rand(cfg.life[0], cfg.life[1]);

      this.fallingStars.push({
        x,
        y: originTopY,
        originTopY,
        size,
        level: effLevel,
        colorKey,
        phase: 'up',
        vx: (Math.random() - 0.5) * (isCompanion ? 40 : (16 + effLevel * 5)),
        vy: -upSpeed,
        gravUp,
        fallAge: 0,
        fallMaxLife: life,
        fallVy: rand(22, 32),
        terminalVy: rand(50, 68) - effLevel * 3,
        swayPhase: Math.random() * Math.PI * 2,
        swayAmp: rand(cfg.sway[0], cfg.sway[1]),
        swayFreq: rand(0.55, 1.0),
        rot: (Math.random() - 0.5) * 0.18,
        spin: (Math.random() - 0.5) * (0.10 + effLevel * 0.018),
        haloMul: cfg.haloMul,
        rayMul: cfg.rayMul,
        holdRatio: cfg.hold,
        trail: []
      });
    }

    _triggerBandStar(i, h, level, isUltra) {
      this._emitStar(i, h, level, false, isUltra);

      if (level >= 4) this.suppressCompanionsTimer = 0.28;

      const cfg = LEVEL_CFG[level];
      let compCount = cfg.comp[0] + Math.floor(Math.random() * (cfg.comp[1] - cfg.comp[0] + 1));
      if (level === 2 && Math.random() > 0.45) compCount = 0;
      if (this.suppressCompanionsTimer > 0.05) compCount = Math.min(compCount, 1);
      compCount = Math.min(compCount, 2);

      for (let k = 1; k <= compCount; k++) {
        const delay = k * rand(0.075, 0.13);
        const hRatio = 0.88 - k * 0.07;
        this.pendingStars.push({
          delay,
          i,
          h: Math.max(MIN_H, h * hRatio),
          level,
          isUltra
        });
      }
    }

    // ---------- 绘制星光 ----------
    _drawStar(s, scale, alpha, dissolve) {
      if (alpha <= 0.015) return;
      const ctx = this.ctx;
      const halfLen = s.size * 0.52 * s.rayMul * scale;
      if (halfLen < 0.6) return;

      const sprites = SPRITES[s.colorKey];
      const rayFactor = Math.max(0, 1 - Math.pow(dissolve, 0.92) * 1.03);
      const rayLen = halfLen * rayFactor;

      ctx.save();
      ctx.globalCompositeOperation = 'lighter';
      ctx.translate(s.x, s.y);
      ctx.rotate(s.rot);

      const haloR = halfLen * s.haloMul * (1 + dissolve * 0.32);
      ctx.globalAlpha = alpha * (0.55 + s.level * 0.045);
      ctx.drawImage(sprites.halo, -haloR, -haloR, haloR * 2, haloR * 2);

      if (rayLen > 1.2) {
        const rayDrawR = rayLen * (128 / 92);
        ctx.globalAlpha = alpha;
        ctx.drawImage(sprites.ray, -rayDrawR, -rayDrawR, rayDrawR * 2, rayDrawR * 2);
      }

      const coreScale = 1 - Math.pow(dissolve, 1.65) * 0.52;
      const coreR = Math.max(2.2, halfLen * 0.22 * coreScale * (1 + dissolve * 0.34));
      ctx.globalAlpha = alpha;
      ctx.drawImage(sprites.core, -coreR, -coreR, coreR * 2, coreR * 2);

      ctx.restore();
    }

    // ---------- 主循环 ----------
    _loop(now) {
      if (!this.running || this.pausedByHidden) return;

      const dt = Math.min(0.05, (now - this.lastTime) / 1000);
      this.lastTime = now;

      const ctx = this.ctx;
      const sx = this.canvas.width / LOGIC_W;
      const sy = this.canvas.height / this.logicH;
      ctx.setTransform(sx, 0, 0, sy, 0, 0);

      // 清屏：支持透明叠加
      ctx.clearRect(0, 0, LOGIC_W, this.logicH);

      // 卡片内容裁剪区
      if (this.cfg.clipCardContent) {
        ctx.save();
        ctx.beginPath();
        ctx.roundRect ? ctx.roundRect(0, this.cardTopOffset, LOGIC_W, CARD_H, 38)
                      : ctx.rect(0, this.cardTopOffset, LOGIC_W, CARD_H);
        ctx.clip();
      }

      // 可选卡片背景
      if (this.cfg.drawCardBg) {
        const bg = ctx.createLinearGradient(0, this.cardTopOffset, 0, this.cardTopOffset + CARD_H);
        bg.addColorStop(0, '#1e1135');
        bg.addColorStop(0.6, '#130a26');
        bg.addColorStop(1, '#080414');
        ctx.fillStyle = bg;
        ctx.fillRect(0, this.cardTopOffset, LOGIC_W, CARD_H);
      }

      // 可选内框
      if (this.cfg.drawFrame) {
        ctx.save();
        const fg = ctx.createLinearGradient(60, this.innerTop, 940, this.innerTop + 876);
        fg.addColorStop(0, 'rgba(255,160,190,0.12)');
        fg.addColorStop(0.5, 'rgba(150,110,255,0.08)');
        fg.addColorStop(1, 'rgba(255,120,210,0.12)');
        ctx.fillStyle = fg;
        ctx.beginPath();
        ctx.roundRect ? ctx.roundRect(62, this.innerTop, 876, 876, 42)
                      : ctx.rect(62, this.innerTop, 876, 876);
        ctx.fill();
        ctx.strokeStyle = 'rgba(255,190,235,0.28)';
        ctx.lineWidth = 3.5;
        ctx.stroke();
        ctx.restore();
      }

      // ---------- 获取 48 段频谱 ----------
      if (this.analyser && this.freqBytes) {
        this.analyser.getByteFrequencyData(this.freqBytes);
        for (let i = 0; i < BARS; i++) {
          let raw = this._bandEnergyFromAnalyser(i);
          raw = Math.max(0, (raw - 0.10) / 0.90);
          const tilt = i <= 13 ? 0.96 : (i <= 29 ? 1.18 : 1.42);
          raw *= tilt * this.cfg.sensitivity;
          let v = Math.pow(Math.min(1, raw), 1.65);
          if (v < 0.045) v = 0;
          this.normNow[i] = v;
        }
      } else {
        for (let i = 0; i < BARS; i++) {
          let raw = this.inputBands[i];
          raw = Math.max(0, (raw - 0.10) / 0.90);
          const tilt = i <= 13 ? 0.96 : (i <= 29 ? 1.18 : 1.42);
          raw *= tilt * this.cfg.sensitivity;
          let v = Math.pow(Math.min(1, raw), 1.65);
          if (v < 0.045) v = 0;
          this.normNow[i] = v;
        }
      }

      // ---------- 柱高更新 ----------
      for (let i = 0; i < BARS; i++) {
        this.prevH[i] = this.curH[i];
        const fresh = this.hasData && (now - this.lastDataAt < 500);
        const baseH = fresh ? MIN_H : IDLE_MIN_H;
        const targetH = baseH + this.normNow[i] * (MAX_H - baseH);
        const k = targetH > this.curH[i] ? 0.78 : 0.18;
        this.curH[i] += (targetH - this.curH[i]) * k;
        this.curH[i] = clamp(this.curH[i], MIN_H, MAX_H);
        if (this.barCooldown[i] > 0) this.barCooldown[i] -= dt;
      }

      // ---------- 三频统计 ----------
      const bandInfo = [];
      for (let b = 0; b < 3; b++) {
        const { start, end } = BANDS[b];
        let maxVal = 0, maxIdx = start, sum = 0, cnt = 0;
        for (let i = start; i <= end; i++) {
          const v = this.normNow[i];
          sum += v; cnt++;
          if (v > maxVal) { maxVal = v; maxIdx = i; }
        }
        const avg = cnt ? sum / cnt : 0;
        const rise = Math.max(0, maxVal - this.bandPeakEma[b]);
        this.bandPeakEma[b] = this.bandPeakEma[b] * 0.78 + maxVal * 0.22;

        const climax = clamp(
          maxVal * 0.62 + rise * 1.6 + Math.max(0, maxVal - avg) * 0.5,
          0, 1
        );

        let level = this._calcLevel(climax, maxVal, rise);
        let isUltra = false;

        if (b === 2 && maxIdx >= 46) {
          isUltra = true;
          level = Math.min(level, 2);
        }

        bandInfo.push({ maxVal, maxIdx, avg, rise, climax, level, isUltra });
      }

      // ---------- 全局调度 ----------
      if (this.globalTriggerCooldown > 0) this.globalTriggerCooldown -= dt;
      if (this.suppressCompanionsTimer > 0) this.suppressCompanionsTimer -= dt;
      for (let b = 0; b < 3; b++) {
        if (this.bandCooldown[b] > 0) this.bandCooldown[b] -= dt;
      }

      const candidates = [];
      for (let b = 0; b < 3; b++) {
        const info = bandInfo[b];
        const { maxIdx, maxVal, rise, climax, level } = info;
        const canTrigger =
          maxVal >= 0.42 &&
          climax >= 0.45 &&
          (rise > 0.032 || maxVal > 0.70) &&
          this.barCooldown[maxIdx] <= 0 &&
          this.bandCooldown[b] <= 0;
        if (canTrigger) {
          candidates.push({
            b, maxIdx, level,
            score: climax * 0.72 + maxVal * 0.28
          });
        }
      }

      if (candidates.length && this.globalTriggerCooldown <= 0) {
        candidates.sort((a, c) => {
          if (c.level !== a.level) return c.level - a.level;
          if (c.b !== a.b) return c.b - a.b;
          return c.score - a.score;
        });

        const win = candidates[0];
        const info = bandInfo[win.b];
        this._triggerBandStar(win.maxIdx, this.curH[win.maxIdx], win.level, info.isUltra);
        this.barCooldown[win.maxIdx] = 0.18;
        this.bandCooldown[win.b] = win.level >= 5 ? 0.38 : (win.level >= 4 ? 0.30 : (win.level >= 3 ? 0.24 : 0.20));
        this.globalTriggerCooldown = win.level >= 5 ? 0.20 : (win.level >= 4 ? 0.15 : 0.085);
      }

      // ---------- 伴星帧队列 ----------
      for (let k = this.pendingStars.length - 1; k >= 0; k--) {
        const p = this.pendingStars[k];
        p.delay -= dt;
        if (p.delay <= 0) {
          if (this.suppressCompanionsTimer <= 0.02) {
            this._emitStar(p.i, p.h, p.level, true, p.isUltra);
          }
          this.pendingStars.splice(k, 1);
        }
      }

      // ---------- 底部动态环境光 ----------
      if (this.cfg.drawCardBg) {
        const wLow = bandInfo[0].avg * 0.5 + bandInfo[0].maxVal * 0.5 + 0.04;
        const wMid = bandInfo[1].avg * 0.5 + bandInfo[1].maxVal * 0.5 + 0.04;
        const wHigh = bandInfo[2].avg * 0.5 + bandInfo[2].maxVal * 0.5 + 0.04;
        const wSum = wLow + wMid + wHigh;

        const cLow = hexToRgb('#39F3FF');
        const cMid = hexToRgb('#B27CFF');
        const cHigh = hexToRgb('#FF69D8');

        const er = (cLow[0] * wLow + cMid[0] * wMid + cHigh[0] * wHigh) / wSum;
        const eg = (cLow[1] * wLow + cMid[1] * wMid + cHigh[1] * wHigh) / wSum;
        const eb = (cLow[2] * wLow + cMid[2] * wMid + cHigh[2] * wHigh) / wSum;

        const avgEnergy = (bandInfo[0].avg + bandInfo[1].avg + bandInfo[2].avg) / 3;
        const maxClimax = Math.max(bandInfo[0].climax, bandInfo[1].climax, bandInfo[2].climax);
        const targetAlpha = clamp(0.07 + avgEnergy * 0.16 + maxClimax * 0.08, 0.06, 0.30);

        const lerp = Math.min(1, dt * 5);
        this.glowRGB[0] += (er - this.glowRGB[0]) * lerp;
        this.glowRGB[1] += (eg - this.glowRGB[1]) * lerp;
        this.glowRGB[2] += (eb - this.glowRGB[2]) * lerp;
        this.glowAlpha += (targetAlpha - this.glowAlpha) * lerp;

        const glow = ctx.createRadialGradient(500, this.baseY - 15, 20, 500, this.baseY - 15, 480);
        glow.addColorStop(0, `rgba(${this.glowRGB[0] | 0},${this.glowRGB[1] | 0},${this.glowRGB[2] | 0},${this.glowAlpha.toFixed(3)})`);
        glow.addColorStop(0.55, `rgba(${this.glowRGB[0] | 0},${this.glowRGB[1] | 0},${this.glowRGB[2] | 0},${(this.glowAlpha * 0.35).toFixed(3)})`);
        glow.addColorStop(1, 'rgba(0,0,0,0)');
        ctx.fillStyle = glow;
        ctx.beginPath();
        ctx.arc(500, this.baseY - 15, 480, Math.PI, 0);
        ctx.fill();
      }

      // 底部衬底渐变(bottomScrimAlpha=0.22,柱在亮封面上也可见)
      // 0.3.217铺满封面底:衬底延到卡片底边(cardTopOffset+CARD_H),柱底下不再露白带
      const scrimBot = this.cardTopOffset + CARD_H;
      const scrim = ctx.createLinearGradient(0, this.baseY - 470, 0, this.baseY + 30);
      scrim.addColorStop(0, 'rgba(5,3,18,0)');
      scrim.addColorStop(1, 'rgba(5,3,18,' + BOTTOM_SCRIM_ALPHA + ')');
      ctx.fillStyle = scrim;
      ctx.fillRect(0, this.baseY - 470, LOGIC_W, scrimBot - (this.baseY - 470));

      // ---------- 画 48 柱 ----------
      for (let i = 0; i < BARS; i++) {
        const h = this.curH[i];
        const x = START_X + i * STEP + (STEP - BAR_W) / 2;
        const y = this.baseY - h;
        const col = barColors[i];

        ctx.save();
        ctx.fillStyle = col;

        // 外层柔光
        ctx.globalAlpha = 0.16;
        ctx.beginPath();
        if (ctx.roundRect) ctx.roundRect(x - 3.5, y - 3.5, BAR_W + 7, h + 7, (BAR_W + 7) / 2);
        else ctx.rect(x - 3.5, y - 3.5, BAR_W + 7, h + 7);
        ctx.fill();

        // 中层柔光
        ctx.globalAlpha = 0.28;
        ctx.beginPath();
        if (ctx.roundRect) ctx.roundRect(x - 1.5, y - 1.5, BAR_W + 3, h + 3, (BAR_W + 3) / 2);
        else ctx.rect(x - 1.5, y - 1.5, BAR_W + 3, h + 3);
        ctx.fill();

        // 实心柱
        ctx.globalAlpha = 1;
        ctx.beginPath();
        if (ctx.roundRect) ctx.roundRect(x, y, BAR_W, h, BAR_W / 2);
        else ctx.rect(x, y, BAR_W, h);
        ctx.fill();

        // 顶部高光
        ctx.fillStyle = 'rgba(255,255,255,0.24)';
        ctx.beginPath();
        if (ctx.roundRect) ctx.roundRect(x + 1.5, y + 1, BAR_W - 3, Math.min(5, h), 2.5);
        else ctx.rect(x + 1.5, y + 1, BAR_W - 3, Math.min(5, h));
        ctx.fill();
        ctx.restore();
      }

      // 结束卡片裁剪：星光可自由弹出画布
      if (this.cfg.clipCardContent) {
        ctx.restore();
      }

      // ---------- 更新并绘制星光 ----------
      for (let idx = this.fallingStars.length - 1; idx >= 0; idx--) {
        const s = this.fallingStars[idx];
        const dotSprite = SPRITES[s.colorKey].dot;

        if (s.phase === 'up') {
          s.vy += s.gravUp * dt;
          s.x += s.vx * dt;
          s.y += s.vy * dt;

          if (s.vy >= -12 || s.y <= MIN_VERTEX_Y) {
            s.phase = 'fall';
            s.fallAge = 0;
            s.vy = s.fallVy;
            s.vx *= 0.20;
          }

          s.trail.push({ x: s.x, y: s.y });
          const maxTrail = s.level >= 4 ? 6 : 4;
          if (s.trail.length > maxTrail) s.trail.shift();

          ctx.save();
          ctx.globalCompositeOperation = 'lighter';
          for (let k = 0; k < s.trail.length; k++) {
            const tr = s.trail[k];
            const ratio = k / s.trail.length;
            const dotR = Math.max(1.2, s.size * (0.06 + ratio * 0.06));
            ctx.globalAlpha = ratio * (s.level >= 4 ? 0.42 : 0.30);
            ctx.drawImage(dotSprite, tr.x - dotR, tr.y - dotR, dotR * 2, dotR * 2);
          }
          ctx.restore();

          this._drawStar(s, 1.0, 0.98, 0);

        } else {
          s.fallAge += dt;
          const tf = s.fallAge / s.fallMaxLife;
          if (tf >= 1 || s.y > this.logicH + 20) {
            this.fallingStars.splice(idx, 1);
            continue;
          }

          const targetVy = s.terminalVy * (1 + tf * 0.22);
          s.vy += (targetVy - s.vy) * Math.min(1, dt * 1.6);
          s.vx *= Math.pow(0.92, dt * 60);

          const sway = Math.sin(s.swayPhase + s.fallAge * s.swayFreq * Math.PI * 2) * s.swayAmp;
          s.x += (s.vx + sway * 0.5) * dt;
          s.y += s.vy * dt;
          s.rot += s.spin * dt;

          s.trail.push({ x: s.x, y: s.y });
          const maxFallTrail = s.level >= 4 ? 7 : 5;
          if (s.trail.length > maxFallTrail) s.trail.shift();

          let scale, alpha, dissolve;
          const hold = s.holdRatio;
          if (tf < hold) {
            scale = 1.0;
            alpha = 0.97;
            dissolve = 0;
          } else {
            const u = (tf - hold) / (1 - hold);
            scale = 1 - Math.pow(u, 1.25) * 0.92;
            alpha = 0.97 * Math.pow(1 - u, 0.85);
            dissolve = Math.min(1, u * 1.12);
          }

          // 避免落回柱顶时重新贴柱
          if (s.y > s.originTopY - 36) {
            dissolve = Math.max(dissolve, 0.82);
          }

          ctx.save();
          ctx.globalCompositeOperation = 'lighter';
          for (let k = 0; k < s.trail.length; k++) {
            const tr = s.trail[k];
            const ratio = k / s.trail.length;
            const dotR = Math.max(1.5, s.size * 0.085 * scale * (0.45 + ratio * 0.55));
            ctx.globalAlpha = ratio * alpha * 0.24;
            ctx.drawImage(dotSprite, tr.x - dotR, tr.y - dotR, dotR * 2, dotR * 2);
          }
          ctx.restore();

          this._drawStar(s, scale, alpha, dissolve);
        }
      }

      this.rafId = requestAnimationFrame(this._loop);
    }
  }

  // 导出：支持 CommonJS / ES Module 打包 / 直接 script 标签
  if (typeof module !== 'undefined' && module.exports) {
    module.exports = StarAudioVisualizer;
  }
  if (typeof global !== 'undefined') {
    global.StarAudioVisualizer = StarAudioVisualizer;
  }
})(typeof window !== 'undefined' ? window : this);
