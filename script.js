/* =========================================================
   Equation Grapher – Main Script
   ========================================================= */

const canvas = document.getElementById("graphCanvas");
const ctx = canvas.getContext("2d");

// UI elements
const modeSelect = document.getElementById("modeSelect");
const eqY = document.getElementById("eqY");
const eqX = document.getElementById("eqX");
const eqYParam = document.getElementById("eqYParam");
const eqR = document.getElementById("eqR");
const lineColor = document.getElementById("lineColor");
const animSpeed = document.getElementById("animSpeed");
const lineWidth = document.getElementById("lineWidth");
const plotBtn = document.getElementById("plotBtn");
const animateBtn = document.getElementById("animateBtn");
const clearBtn = document.getElementById("clearBtn");
const exportBtn = document.getElementById("exportBtn");
const themeToggle = document.getElementById("themeToggle");
const galleryEl = document.getElementById("gallery");
const drawingInfo = document.getElementById("drawingInfo");
const infoTitle = document.getElementById("infoTitle");
const infoEq = document.getElementById("infoEq");
const infoDesc = document.getElementById("infoDesc");
const progressFill = document.getElementById("progressFill");
const curveInfo = document.getElementById("curveInfo");
const aboutContent = document.getElementById("aboutContent");

// State
let width, height;
let scale = 40;          // pixels per unit
let offsetX = 0;
let offsetY = 0;
let isAnimating = false;
let animId = null;
let currentPoints = [];

// ========== Gallery of beautiful curves ==========
const gallery = [
  {
    id: "heart",
    name: "Heart of Love",
    type: "Parametric",
    mode: "parametric",
    x: "16 * sin(t)^3",
    y: "13 * cos(t) - 5 * cos(2*t) - 2 * cos(3*t) - cos(4*t)",
    range: [0, 2 * Math.PI],
    scale: 8,
    color: "#ff4d6d",
    title: "The Heart Curve",
    desc: "A classic parametric heart. Perfect for Valentine’s Day or just pure mathematical romance. Slowly drawn so you can appreciate every curve."
  },
  {
    id: "rose",
    name: "Rose (4 petals)",
    type: "Polar",
    mode: "polar",
    r: "2 * cos(2 * theta)",
    range: [0, 2 * Math.PI],
    scale: 55,
    color: "#ff6b6b",
    title: "Rose Curve",
    desc: "r = a cos(kθ). When k is even you get 2k petals. This elegant flower appears often in polar coordinate lessons."
  },
  {
    id: "cardioid",
    name: "Cardioid",
    type: "Polar",
    mode: "polar",
    r: "1.5 * (1 - cos(theta))",
    range: [0, 2 * Math.PI],
    scale: 45,
    color: "#ffa94d",
    title: "Cardioid",
    desc: "Looks like a heart (cardio = heart). Formed by a circle rolling around another circle of the same radius."
  },
  {
    id: "butterfly",
    name: "Butterfly",
    type: "Polar",
    mode: "polar",
    r: "exp(sin(theta)) - 2 * cos(4 * theta) + sin(theta / 12)^5",
    range: [0, 12 * Math.PI],
    scale: 28,
    color: "#cc5de8",
    title: "Butterfly Curve",
    desc: "A stunning polar curve discovered by Temple H. Fay. It looks like a delicate butterfly with many overlapping wings."
  },
  {
    id: "spiral",
    name: "Archimedean Spiral",
    type: "Polar",
    mode: "polar",
    r: "0.25 * theta",
    range: [0, 8 * Math.PI],
    scale: 18,
    color: "#51cf66",
    title: "Archimedean Spiral",
    desc: "r = aθ. The distance between successive turns is constant. Archimedes studied this curve over 2000 years ago."
  },
  {
    id: "lemniscate",
    name: "Lemniscate (∞)",
    type: "Polar",
    mode: "polar",
    r: "sqrt(3 * cos(2 * theta))",
    range: [-Math.PI / 4, Math.PI / 4],
    scale: 70,
    color: "#339af0",
    title: "Lemniscate of Bernoulli",
    desc: "The infinity symbol ∞. A figure-eight curve with beautiful mathematical properties related to elliptic integrals."
  },
  {
    id: "lissajous",
    name: "Lissajous",
    type: "Parametric",
    mode: "parametric",
    x: "sin(3 * t)",
    y: "sin(4 * t)",
    range: [0, 2 * Math.PI],
    scale: 90,
    color: "#20c997",
    title: "Lissajous Curve",
    desc: "Created by the intersection of two perpendicular harmonic oscillations. Used in physics and oscilloscopes."
  },
  {
    id: "circle",
    name: "Circle",
    type: "Parametric",
    mode: "parametric",
    x: "cos(t)",
    y: "sin(t)",
    range: [0, 2 * Math.PI],
    scale: 100,
    color: "#748ffc",
    title: "Unit Circle",
    desc: "The simplest and most important closed curve. x = cos(t), y = sin(t)."
  },
  {
    id: "sine",
    name: "Sine Wave",
    type: "Explicit",
    mode: "explicit",
    y: "sin(x)",
    range: [-2 * Math.PI, 2 * Math.PI],
    scale: 50,
    color: "#15aabf",
    title: "Sine Wave",
    desc: "The fundamental wave. Appears everywhere from sound to quantum mechanics."
  },
  {
    id: "damped",
    name: "Damped Sine",
    type: "Explicit",
    mode: "explicit",
    y: "sin(x) * exp(-0.15 * abs(x))",
    range: [-12, 12],
    scale: 35,
    color: "#e64980",
    title: "Damped Oscillation",
    desc: "A sine wave that slowly loses energy. Models real-world systems with friction or resistance."
  }
];

// ========== Setup ==========
function resizeCanvas() {
  const wrapper = canvas.parentElement;
  const dpr = window.devicePixelRatio || 1;
  width = wrapper.clientWidth;
  height = wrapper.clientHeight;
  canvas.width = width * dpr;
  canvas.height = height * dpr;
  canvas.style.width = width + "px";
  canvas.style.height = height + "px";
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  offsetX = width / 2;
  offsetY = height / 2;
  drawGrid();
}

function drawGrid() {
  ctx.clearRect(0, 0, width, height);

  // Background
  ctx.fillStyle = getComputedStyle(document.documentElement).getPropertyValue("--surface").trim() || "#1a1d27";
  ctx.fillRect(0, 0, width, height);

  const gridColor = getComputedStyle(document.documentElement).getPropertyValue("--border").trim() || "#2e3345";
  const axisColor = getComputedStyle(document.documentElement).getPropertyValue("--text-muted").trim() || "#9aa0b0";

  // Grid lines
  ctx.strokeStyle = gridColor;
  ctx.lineWidth = 1;
  ctx.beginPath();

  const step = scale;
  // Vertical
  for (let x = offsetX % step; x < width; x += step) {
    ctx.moveTo(x, 0);
    ctx.lineTo(x, height);
  }
  // Horizontal
  for (let y = offsetY % step; y < height; y += step) {
    ctx.moveTo(0, y);
    ctx.lineTo(width, y);
  }
  ctx.stroke();

  // Axes
  ctx.strokeStyle = axisColor;
  ctx.lineWidth = 1.5;
  ctx.beginPath();
  ctx.moveTo(0, offsetY);
  ctx.lineTo(width, offsetY);
  ctx.moveTo(offsetX, 0);
  ctx.lineTo(offsetX, height);
  ctx.stroke();
}

// Convert math coords → canvas
function toCanvas(x, y) {
  return {
    x: offsetX + x * scale,
    y: offsetY - y * scale
  };
}

// ========== Evaluation helpers ==========
function compileExpr(expr, vars) {
  try {
    return math.compile(expr);
  } catch (e) {
    console.error("Compile error:", e);
    return null;
  }
}

function evalExpr(compiled, scope) {
  try {
    return compiled.evaluate(scope);
  } catch {
    return NaN;
  }
}

// ========== Generate points ==========
function generatePoints(mode, options) {
  const points = [];
  const steps = options.steps || 1200;
  const [tMin, tMax] = options.range || [-10, 10];
  const dt = (tMax - tMin) / steps;

  if (mode === "explicit") {
    const compiled = compileExpr(options.y, ["x"]);
    if (!compiled) return [];
    for (let i = 0; i <= steps; i++) {
      const x = tMin + i * dt;
      const y = evalExpr(compiled, { x });
      if (isFinite(y)) points.push({ x, y });
    }
  } else if (mode === "parametric") {
    const cx = compileExpr(options.x, ["t"]);
    const cy = compileExpr(options.y, ["t"]);
    if (!cx || !cy) return [];
    for (let i = 0; i <= steps; i++) {
      const t = tMin + i * dt;
      const x = evalExpr(cx, { t });
      const y = evalExpr(cy, { t });
      if (isFinite(x) && isFinite(y)) points.push({ x, y });
    }
  } else if (mode === "polar") {
    const cr = compileExpr(options.r.replace(/θ/g, "theta"), ["theta", "t"]);
    if (!cr) return [];
    for (let i = 0; i <= steps; i++) {
      const theta = tMin + i * dt;
      const r = evalExpr(cr, { theta, t: theta });
      if (isFinite(r)) {
        points.push({
          x: r * Math.cos(theta),
          y: r * Math.sin(theta)
        });
      }
    }
  }
  return points;
}

// ========== Drawing ==========
function drawPoints(points, color, width, from = 0, to = points.length) {
  if (points.length < 2) return;

  ctx.strokeStyle = color;
  ctx.lineWidth = width;
  ctx.lineJoin = "round";
  ctx.lineCap = "round";
  ctx.beginPath();

  let started = false;
  for (let i = from; i < to; i++) {
    const p = toCanvas(points[i].x, points[i].y);
    if (!started) {
      ctx.moveTo(p.x, p.y);
      started = true;
    } else {
      ctx.lineTo(p.x, p.y);
    }
  }
  ctx.stroke();
}

function plotCurrent(animated = false) {
  const mode = modeSelect.value;
  let options = {};

  if (mode === "explicit") {
    options = {
      y: eqY.value.trim(),
      range: [-2 * Math.PI * 2, 2 * Math.PI * 2],
      steps: 1500
    };
  } else if (mode === "parametric") {
    options = {
      x: eqX.value.trim(),
      y: eqYParam.value.trim(),
      range: [0, 2 * Math.PI],
      steps: 1500
    };
  } else {
    options = {
      r: eqR.value.trim(),
      range: [0, 2 * Math.PI * 4],
      steps: 2000
    };
  }

  // Auto range for polar/parametric if needed
  currentPoints = generatePoints(mode, options);
  if (currentPoints.length === 0) {
    alert("Could not parse equation. Check syntax.");
    return;
  }

  // Auto scale if points are far
  autoFit(currentPoints);

  drawGrid();
  if (!animated) {
    drawPoints(currentPoints, lineColor.value, parseFloat(lineWidth.value));
  }
}

function autoFit(points) {
  if (points.length === 0) return;
  let minX = Infinity, maxX = -Infinity, minY = Infinity, maxY = -Infinity;
  for (const p of points) {
    minX = Math.min(minX, p.x);
    maxX = Math.max(maxX, p.x);
    minY = Math.min(minY, p.y);
    maxY = Math.max(maxY, p.y);
  }
  const rangeX = maxX - minX || 1;
  const rangeY = maxY - minY || 1;
  const padding = 0.15;
  const scaleX = (width * (1 - 2 * padding)) / rangeX;
  const scaleY = (height * (1 - 2 * padding)) / rangeY;
  scale = Math.min(scaleX, scaleY, 120);
  // Keep origin roughly centered
  offsetX = width / 2 - ((minX + maxX) / 2) * scale;
  offsetY = height / 2 + ((minY + maxY) / 2) * scale;
}

// ========== Animation ==========
function animateDrawing(points, meta = {}) {
  if (isAnimating) {
    cancelAnimationFrame(animId);
    isAnimating = false;
  }

  drawGrid();
  isAnimating = true;
  drawingInfo.classList.remove("hidden");

  infoTitle.textContent = meta.title || "Drawing…";
  infoEq.textContent = meta.eq || "";
  infoDesc.textContent = meta.desc || "";
  progressFill.style.width = "0%";

  // Show on right panel too
  aboutContent.classList.add("hidden");
  curveInfo.classList.remove("hidden");
  curveInfo.innerHTML = `
    <h3>${meta.title || "Curve"}</h3>
    <div class="eq">${meta.eq || ""}</div>
    <p>${meta.desc || ""}</p>
  `;

  const total = points.length;
  const speed = parseInt(animSpeed.value, 10); // higher = faster
  const pointsPerFrame = Math.max(1, Math.floor(speed * 1.8));
  let index = 0;

  function frame() {
    if (!isAnimating) return;

    const next = Math.min(index + pointsPerFrame, total);
    drawPoints(points, lineColor.value, parseFloat(lineWidth.value), 0, next);
    // Redraw only the new segment for performance is possible,
    // but full redraw of prefix is simple and looks smooth enough.

    // Actually for better performance we only stroke the new part:
    // (we already drew 0→index before, so just draw index→next)
    // But because of anti-aliasing it's cleaner to redraw occasionally.
    // Simple version: redraw everything up to next every few frames.

    index = next;
    const pct = (index / total) * 100;
    progressFill.style.width = pct + "%";

    if (index < total) {
      animId = requestAnimationFrame(frame);
    } else {
      isAnimating = false;
      progressFill.style.width = "100%";
      setTimeout(() => {
        drawingInfo.classList.add("hidden");
      }, 1800);
    }
  }

  // Better progressive drawing: only stroke new segments
  let lastDrawn = 0;
  function smartFrame() {
    if (!isAnimating) return;

    const next = Math.min(lastDrawn + pointsPerFrame, total);
    if (next > lastDrawn) {
      ctx.strokeStyle = lineColor.value;
      ctx.lineWidth = parseFloat(lineWidth.value);
      ctx.lineJoin = "round";
      ctx.lineCap = "round";
      ctx.beginPath();
      const start = toCanvas(points[lastDrawn].x, points[lastDrawn].y);
      ctx.moveTo(start.x, start.y);
      for (let i = lastDrawn + 1; i < next; i++) {
        const p = toCanvas(points[i].x, points[i].y);
        ctx.lineTo(p.x, p.y);
      }
      ctx.stroke();
    }
    lastDrawn = next;
    progressFill.style.width = (lastDrawn / total) * 100 + "%";

    if (lastDrawn < total) {
      animId = requestAnimationFrame(smartFrame);
    } else {
      isAnimating = false;
      progressFill.style.width = "100%";
      setTimeout(() => drawingInfo.classList.add("hidden"), 2000);
    }
  }

  smartFrame();
}

// ========== Gallery click ==========
function loadGalleryItem(item) {
  // Update UI mode
  modeSelect.value = item.mode;
  updateModeUI();

  if (item.mode === "explicit") {
    eqY.value = item.y;
  } else if (item.mode === "parametric") {
    eqX.value = item.x;
    eqYParam.value = item.y;
  } else {
    eqR.value = item.r;
  }

  lineColor.value = item.color || "#ff4d6d";
  scale = item.scale || 40;

  // Highlight
  document.querySelectorAll(".gallery-item").forEach(el => el.classList.remove("active"));
  const el = document.querySelector(`[data-id="${item.id}"]`);
  if (el) el.classList.add("active");

  // Generate & animate
  const options = {
    range: item.range,
    steps: item.mode === "polar" ? 2500 : 1800
  };
  if (item.mode === "explicit") options.y = item.y;
  if (item.mode === "parametric") {
    options.x = item.x;
    options.y = item.y;
  }
  if (item.mode === "polar") options.r = item.r;

  const points = generatePoints(item.mode, options);
  currentPoints = points;

  // Reset transform for gallery items
  offsetX = width / 2;
  offsetY = height / 2;
  scale = item.scale || 40;

  const eqText =
    item.mode === "explicit"
      ? `y = ${item.y}`
      : item.mode === "parametric"
      ? `x(t) = ${item.x}\ny(t) = ${item.y}`
      : `r(θ) = ${item.r}`;

  animateDrawing(points, {
    title: item.title,
    eq: eqText,
    desc: item.desc
  });
}

// ========== Mode UI ==========
function updateModeUI() {
  const mode = modeSelect.value;
  document.getElementById("explicitInputs").classList.toggle("hidden", mode !== "explicit");
  document.getElementById("parametricInputs").classList.toggle("hidden", mode !== "parametric");
  document.getElementById("polarInputs").classList.toggle("hidden", mode !== "polar");
}

// ========== Theme ==========
function toggleTheme() {
  const html = document.documentElement;
  const current = html.getAttribute("data-theme");
  if (current === "light") {
    html.removeAttribute("data-theme");
    themeToggle.textContent = "🌙";
  } else {
    html.setAttribute("data-theme", "light");
    themeToggle.textContent = "☀️";
  }
  // Redraw so grid colors update
  drawGrid();
  if (currentPoints.length) {
    drawPoints(currentPoints, lineColor.value, parseFloat(lineWidth.value));
  }
}

// ========== Export ==========
function exportPNG() {
  const link = document.createElement("a");
  link.download = "equation-graph.png";
  link.href = canvas.toDataURL("image/png");
  link.click();
}

// ========== Init ==========
function buildGallery() {
  gallery.forEach(item => {
    const div = document.createElement("div");
    div.className = "gallery-item";
    div.dataset.id = item.id;
    div.innerHTML = `
      <span class="name">${item.name}</span>
      <span class="type">${item.type}</span>
    `;
    div.addEventListener("click", () => loadGalleryItem(item));
    galleryEl.appendChild(div);
  });
}

function init() {
  resizeCanvas();
  buildGallery();
  updateModeUI();

  // Events
  window.addEventListener("resize", () => {
    resizeCanvas();
    if (currentPoints.length && !isAnimating) {
      drawPoints(currentPoints, lineColor.value, parseFloat(lineWidth.value));
    }
  });

  modeSelect.addEventListener("change", updateModeUI);
  plotBtn.addEventListener("click", () => plotCurrent(false));
  animateBtn.addEventListener("click", () => {
    plotCurrent(false); // generate points first
    if (currentPoints.length) {
      animateDrawing(currentPoints, {
        title: "Custom Equation",
        eq: modeSelect.value === "explicit"
          ? `y = ${eqY.value}`
          : modeSelect.value === "parametric"
          ? `x = ${eqX.value} , y = ${eqYParam.value}`
          : `r = ${eqR.value}`,
        desc: "Your custom curve being drawn live."
      });
    }
  });
  clearBtn.addEventListener("click", () => {
    isAnimating = false;
    cancelAnimationFrame(animId);
    currentPoints = [];
    drawGrid();
    drawingInfo.classList.add("hidden");
    curveInfo.classList.add("hidden");
    aboutContent.classList.remove("hidden");
  });
  exportBtn.addEventListener("click", exportPNG);
  themeToggle.addEventListener("click", toggleTheme);

  // Keyboard shortcut
  document.addEventListener("keydown", e => {
    if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) {
      plotCurrent(false);
    }
  });

  // Initial empty grid
  drawGrid();
}

init();
