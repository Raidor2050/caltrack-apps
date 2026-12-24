(function () {
  'use strict';
  var doc = document.documentElement;
  doc.classList.remove('no-js');
  doc.classList.add('js');

  var reduce = window.matchMedia('(prefers-reduced-motion: reduce)');
  var $ = function (id) { return document.getElementById(id); };
  var fmt = function (n) { return Math.round(n).toLocaleString('en-US'); };

  /* ---------- Count-up numbers ---------- */
  function countUp(el) {
    var target = +el.getAttribute('data-count');
    if (reduce.matches) { el.textContent = fmt(target); return; }
    var start = null, dur = 1600;
    function step(ts) {
      if (start === null) start = ts;
      var p = Math.min(1, (ts - start) / dur);
      var e = 1 - Math.pow(1 - p, 3);
      el.textContent = fmt(target * e);
      if (p < 1) requestAnimationFrame(step);
    }
    requestAnimationFrame(step);
  }

  /* ---------- Hero: fill the ring ---------- */
  var hero = document.querySelector('.hero');
  requestAnimationFrame(function () {
    setTimeout(function () {
      hero.classList.add('in');
      document.querySelectorAll('.hero [data-count]').forEach(countUp);
    }, 250);
  });

  /* ---------- Scroll reveal (staggered via --i) ---------- */
  var reveals = document.querySelectorAll('.reveal');
  if ('IntersectionObserver' in window) {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) {
        if (en.isIntersecting) { en.target.classList.add('in'); io.unobserve(en.target); }
      });
    }, { threshold: 0.15, rootMargin: '0px 0px -40px 0px' });
    reveals.forEach(function (el) { io.observe(el); });
  } else {
    reveals.forEach(function (el) { el.classList.add('in'); });
  }

  /* ---------- Pip: eyes follow, hop on tap ---------- */
  var pipBtn = $('pipHero');
  var eyes = pipBtn ? pipBtn.querySelectorAll('.pip-eye') : [];
  var pending = false, px = 0, py = 0;
  function lookAt() {
    pending = false;
    eyes.forEach(function (eye) {
      var pupil = eye.querySelector('.pip-pupil');
      var r = eye.getBoundingClientRect();
      var cx = r.left + r.width / 2, cy = r.top + r.height / 2;
      var dx = px - cx, dy = py - cy;
      var d = Math.sqrt(dx * dx + dy * dy) || 1;
      var m = Math.min(1, d / 260);
      var mx = (dx / d) * 8 * m, my = (dy / d) * 9 * m;
      pupil.style.transform = 'translate(' + mx.toFixed(1) + 'px,' + my.toFixed(1) + 'px)';
    });
  }
  function track(x, y) {
    px = x; py = y;
    if (!pending) { pending = true; requestAnimationFrame(lookAt); }
  }
  window.addEventListener('pointermove', function (e) { track(e.clientX, e.clientY); }, { passive: true });

  function hop(el) {
    if (!el || reduce.matches) return;
    el.classList.remove('hop');
    void el.getBoundingClientRect();
    el.classList.add('hop');
  }
  if (pipBtn) {
    pipBtn.addEventListener('click', function () { hop(pipBtn); });
    pipBtn.addEventListener('mouseenter', function () { hop(pipBtn); });
    pipBtn.addEventListener('animationend', function (e) {
      if (e.animationName === 'hop') pipBtn.classList.remove('hop');
    });
  }

  /* ---------- Stick-figure exercise demos ---------- */
  var path = $('stickPath'), head = $('stickHead'), stickSvg = $('stick'), label = $('exLabel');
  var L = 17; // limb segment length
  function lerp(a, b, t) { return a + (b - a) * t; }
  function polar(o, ang, len) { // angle in degrees, 0 = straight down, positive = towards +x
    var a = ang * Math.PI / 180;
    return [o[0] + Math.sin(a) * len, o[1] + Math.cos(a) * len];
  }
  function ik(hip, foot, dir) { // two-bone: knee position, bending towards dir (+1 forward / right)
    var dx = foot[0] - hip[0], dy = foot[1] - hip[1];
    var d = Math.min(Math.sqrt(dx * dx + dy * dy), 2 * L - 0.01);
    var mx = hip[0] + dx / 2, my = hip[1] + dy / 2;
    var h = Math.sqrt(Math.max(0, L * L - (d / 2) * (d / 2)));
    var nx = -dy / (d || 1), ny = dx / (d || 1);
    return [mx - nx * h * dir, my - ny * h * dir];
  }
  var moves = {
    jack: {
      name: 'Jumping jacks · 40 s', aria: 'A stick figure demonstrating jumping jacks', speed: 1.4,
      pose: function (p) {
        var lift = -5 * Math.sin(p * Math.PI);
        var hip = [50, 62 + lift], neck = [50, 32 + lift];
        var arm = lerp(18, 160, p), leg = lerp(4, 24, p);
        var le = polar(neck, -arm, 15), lh = polar(le, -arm - 10, 14);
        var re = polar(neck, arm, 15), rh = polar(re, arm + 10, 14);
        var lk = polar(hip, -leg, L), lf = polar(lk, -leg, L);
        var rk = polar(hip, leg, L), rf = polar(rk, leg, L);
        return { neck: neck, hip: hip, le: le, lh: lh, re: re, rh: rh, lk: lk, lf: lf, rk: rk, rf: rf };
      }
    },
    squat: {
      name: 'Squats · 12 reps', aria: 'A stick figure demonstrating a bodyweight squat', speed: 0.7,
      pose: function (p) {
        var hip = [lerp(50, 42, p), lerp(62, 78, p)];
        var lean = lerp(0, 22, p);
        var neck = polar(hip, 180 - lean, 30);
        var lf = [44, 96], rf = [56, 96];
        var lk = ik(hip, lf, 1), rk = ik([hip[0] + 2, hip[1]], rf, 1);
        var arm = lerp(10, 85, p) + lean * 0.3;
        var le = polar(neck, arm, 15), lh = polar(le, arm, 14);
        var re = polar(neck, arm - 6, 15), rh = polar(re, arm - 6, 14);
        return { neck: neck, hip: hip, le: le, lh: lh, re: re, rh: rh, lk: lk, lf: lf, rk: rk, rf: rf };
      }
    },
    knees: {
      name: 'High knees · 30 s', aria: 'A stick figure demonstrating high knees', speed: 1.6,
      pose: function (p) {
        var bob = -3 * Math.abs(Math.sin(p * Math.PI * 2));
        var hip = [50, 62 + bob], neck = [50, 32 + bob];
        var a = p < 0.5 ? Math.sin(p * 2 * Math.PI) : 0;
        var b = p >= 0.5 ? Math.sin((p - 0.5) * 2 * Math.PI) : 0;
        var lk = polar(hip, lerp(0, 95, a), L), lf = polar(lk, lerp(0, 10, a), L);
        var rk = polar(hip, lerp(0, 95, b), L), rf = polar(rk, lerp(0, 10, b), L);
        var le = polar(neck, lerp(-20, 40, b), 14), lh = polar(le, lerp(-20, 120, b), 13);
        var re = polar(neck, lerp(-20, 40, a), 14), rh = polar(re, lerp(-20, 120, a), 13);
        return { neck: neck, hip: hip, le: le, lh: lh, re: re, rh: rh, lk: lk, lf: lf, rk: rk, rf: rf };
      }
    }
  };
  function pt(a) { return a[0].toFixed(1) + ' ' + a[1].toFixed(1); }
  function draw(s) {
    var d = 'M' + pt(s.neck) + 'L' + pt(s.hip) +
      'M' + pt(s.lh) + 'L' + pt(s.le) + 'L' + pt(s.neck) + 'L' + pt(s.re) + 'L' + pt(s.rh) +
      'M' + pt(s.lf) + 'L' + pt(s.lk) + 'L' + pt(s.hip) + 'L' + pt(s.rk) + 'L' + pt(s.rf);
    path.setAttribute('d', d);
    var sx = s.neck[0] - s.hip[0], sy = s.neck[1] - s.hip[1], sl = Math.sqrt(sx * sx + sy * sy) || 1;
    var hd = [s.neck[0] + sx / sl * 10, s.neck[1] + sy / sl * 10];
    head.setAttribute('cx', hd[0].toFixed(1));
    head.setAttribute('cy', hd[1].toFixed(1));
  }
  var current = moves.jack, t0 = performance.now(), visible = true, raf = 0;
  function frame(ts) {
    raf = 0;
    var cyc = ((ts - t0) / 1000 * current.speed) % 1;
    var p = current === moves.knees ? cyc : (1 - Math.cos(cyc * 2 * Math.PI)) / 2;
    draw(current.pose(p));
    if (visible && !reduce.matches) raf = requestAnimationFrame(frame);
  }
  function start() {
    if (reduce.matches) { draw(current.pose(current === moves.knees ? 0.25 : 0.6)); return; }
    if (!raf) raf = requestAnimationFrame(frame);
  }
  if (path) {
    if ('IntersectionObserver' in window) {
      new IntersectionObserver(function (en) {
        visible = en[0].isIntersecting;
        if (visible) start();
      }).observe(stickSvg);
    }
    start();
    document.querySelectorAll('.tab').forEach(function (btn) {
      btn.addEventListener('click', function () {
        document.querySelectorAll('.tab').forEach(function (b) { b.setAttribute('aria-pressed', 'false'); });
        btn.setAttribute('aria-pressed', 'true');
        current = moves[btn.getAttribute('data-move')];
        t0 = performance.now();
        label.textContent = current.name;
        stickSvg.setAttribute('aria-label', current.aria);
        start();
      });
    });
  }

  /* ---------- Water glass demo ---------- */
  var GOAL = 2500, water = 0;
  var level = $('waterLevel'), wAmt = $('wAmt'), wNext = $('wNext');
  function timeStr(d) {
    return d.toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' });
  }
  function nextGlass() {
    var d = new Date(Date.now() + 75 * 60000);
    d.setMinutes(Math.ceil(d.getMinutes() / 30) * 30, 0, 0);
    return timeStr(d);
  }
  function renderWater() {
    var f = Math.min(1, water / GOAL);
    level.style.transform = 'translateY(' + (150 - 142 * f).toFixed(1) + 'px)';
    wAmt.textContent = fmt(water);
    if (water === 0) wNext.textContent = 'Start with a glass now.';
    else if (water >= GOAL) wNext.textContent = 'Goal reached — Pip is cheering! 🎉';
    else wNext.textContent = 'Nice. Next glass by ' + nextGlass() + '.';
  }
  if (level) {
    $('wAdd').addEventListener('click', function () {
      water = Math.min(GOAL, water + 250);
      renderWater();
      if (water >= GOAL) hop(pipBtn);
    });
    $('wReset').addEventListener('click', function () { water = 0; renderWater(); });
    renderWater();
  }

  /* ---------- Grams slider: range tightens when weighed ---------- */
  var KCAL_PER_G = 1.75; // chicken biryani, approx.
  var grams = $('grams'), weighed = false;
  var gRange = $('gRange'), gBand = $('gBand'), gMid = $('gMid'), gVal = $('gVal'), gMode = $('gMode'), gNote = $('gNote');
  var SCALE_MAX = 1200; // kcal shown across the track
  function renderGrams() {
    var g = +grams.value, mid = g * KCAL_PER_G;
    var spread = weighed ? 0.08 : 0.25;
    if (!weighed) mid = 350 * KCAL_PER_G * 1.05;
    var lo = Math.round(mid * (1 - spread) / 10) * 10, hi = Math.round(mid * (1 + spread) / 10) * 10;
    gRange.textContent = (weighed ? '' : '~') + fmt(lo) + '–' + fmt(hi);
    gBand.style.left = (lo / SCALE_MAX * 100) + '%';
    gBand.style.width = ((hi - lo) / SCALE_MAX * 100) + '%';
    gMid.style.left = 'calc(' + (mid / SCALE_MAX * 100) + '% - 2px)';
    gVal.textContent = weighed ? g + ' g' : '— (1 plate, guessed)';
    gMode.textContent = weighed ? 'weighed · ' + g + ' g' : 'eyeballed portion';
    gNote.textContent = weighed
      ? 'Weighed: the range is about ±8%, down from ±25% for a guess.'
      : "Move the slider like you've weighed it, and watch the range tighten.";
  }
  if (grams) {
    grams.addEventListener('input', function () { weighed = true; renderGrams(); });
    $('gReset').addEventListener('click', function () { weighed = false; grams.value = 350; renderGrams(); });
    renderGrams();
  }

  /* ---------- Widget preview ---------- */
  var kcal = 1240, glasses = 6, KGOAL = 1800;
  var drops = $('wgDrops'), wPip = $('wPip');
  function renderWidget(pop) {
    $('wgKcal').textContent = fmt(kcal);
    $('wgKbar').style.setProperty('--w', Math.min(100, kcal / KGOAL * 100) + '%');
    $('wgWater').textContent = glasses + ' / 10 glasses';
    drops.innerHTML = '';
    for (var i = 0; i < 10; i++) {
      var s = document.createElement('i');
      s.className = 'drop' + (i < glasses ? ' on' : '') + (pop && i === glasses - 1 ? ' pop' : '');
      drops.appendChild(s);
    }
    if (pop) setTimeout(function () { var p = drops.querySelector('.pop'); if (p) p.classList.remove('pop'); }, 220);
  }
  function miniHop() {
    if (reduce.matches) return;
    wPip.classList.remove('hop'); void wPip.offsetWidth; wPip.classList.add('hop');
  }
  if (drops) {
    $('wgMeal').addEventListener('click', function () {
      kcal = kcal + 350 > 2400 ? 1240 : kcal + 350; renderWidget(false); miniHop();
    });
    $('wgGlass').addEventListener('click', function () {
      glasses = glasses >= 10 ? 0 : glasses + 1; renderWidget(true); miniHop();
    });
    renderWidget(false);
  }
})();
