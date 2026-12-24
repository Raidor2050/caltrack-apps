(function () {
  "use strict";
  var reduce = !!(window.matchMedia && matchMedia("(prefers-reduced-motion: reduce)").matches);
  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };
  var hasIO = "IntersectionObserver" in window;
  function io(fn, opts) { return hasIO ? new IntersectionObserver(fn, opts) : null; }

  /* ---------- nav shadow + scroll progress ---------- */
  var nav = $(".nav"), prog = $(".progress"), ticking = false;
  function onScroll() {
    if (ticking) return; ticking = true;
    requestAnimationFrame(function () {
      ticking = false;
      var y = window.scrollY || 0, h = document.documentElement.scrollHeight - innerHeight;
      nav.classList.toggle("scrolled", y > 8);
      prog.style.transform = "scaleX(" + (h > 0 ? Math.min(1, y / h) : 0).toFixed(4) + ")";
    });
  }
  addEventListener("scroll", onScroll, { passive: true }); onScroll();

  /* ---------- reveals (once) and live animation (while on screen) ---------- */
  $$(".steps .rv").forEach(function (el, k) { el.style.setProperty("--d", k * 0.09 + "s"); });
  $$(".sec").forEach(function (s) { var r = $$(".rv", s); if (r[1]) r[1].style.setProperty("--d", ".12s"); });
  var rvIO = io(function (es) {
    es.forEach(function (e) { if (e.isIntersecting) { e.target.classList.add("in"); rvIO.unobserve(e.target); } });
  }, { rootMargin: "0px 0px -10% 0px", threshold: 0.12 });
  $$(".rv").forEach(function (el) { if (rvIO && !reduce) rvIO.observe(el); else el.classList.add("in"); });
  var liveIO = io(function (es) {
    es.forEach(function (e) { e.target.classList.toggle("live", e.isIntersecting); });
  }, { rootMargin: "10% 0px" });
  $$(".sec, .hero").forEach(function (s) { if (liveIO) liveIO.observe(s); else s.classList.add("live"); });

  /* ---------- Pip rig ---------- */
  // keyframe tracks: [time ms, value, ease]; ease applies to the segment ending at that key
  var E = {
    io: function (u) { return u < 0.5 ? 4 * u * u * u : 1 - Math.pow(-2 * u + 2, 3) / 2; },
    o: function (u) { return 1 - (1 - u) * (1 - u); },   // decelerate (rise of an arc)
    i: function (u) { return u * u; },                   // accelerate (fall of an arc)
    l: function (u) { return u; }
  };
  function sample(tr, t) {
    if (t <= tr[0][0]) return tr[0][1];
    for (var i = 1; i < tr.length; i++) {
      var b = tr[i];
      if (t < b[0]) {
        var a = tr[i - 1];
        if (typeof b[1] !== "number") return a[1];
        var u = (t - a[0]) / (b[0] - a[0]);
        return a[1] + (b[1] - a[1]) * E[b[2] || "io"](u);
      }
    }
    return tr[tr.length - 1][1];
  }
  var REST = { x: 0, y: 0, sy: 1, lean: 0, aL: 18, aR: 18, o: 0.5, m: "smile", e: "open" };
  var A = {
    // anticipation crouch -> stretch launch -> arc -> stretch fall -> squash landing -> overlapping settle
    hop: { dur: 1150, tr: {
      y: [[0, 0], [200, 0], [280, -20, "i"], [520, -72, "o"], [760, 0, "i"], [1150, 0]],
      sy: [[0, 1], [200, 0.8], [280, 1.18, "o"], [520, 1.0], [740, 1.1, "i"], [820, 0.78, "o"], [980, 1.06], [1150, 1]],
      aL: [[0, 18], [200, 8], [400, 120, "o"], [760, 50], [840, 10, "o"], [1150, 18]],
      aR: [[0, 18], [200, 8], [400, 120, "o"], [760, 50], [840, 10, "o"], [1150, 18]],
      lean: [[0, 0], [200, -4], [500, 3], [900, 0]],
      m: [[0, "smile"], [260, "big"], [860, "smile"]],
      e: [[0, "open"], [120, "happy"], [260, "open"], [800, "happy"], [1000, "open"]] } },
    drop: { dur: 1100, tr: {
      y: [[0, -320], [460, 0, "i"], [1100, 0]],
      sy: [[0, 1.16], [440, 1.14], [540, 0.74, "o"], [700, 1.08], [860, 0.97], [1100, 1]],
      aL: [[0, 120], [460, 100], [540, 6, "o"], [760, 26], [1100, 18]],
      aR: [[0, 120], [460, 100], [540, 6, "o"], [760, 26], [1100, 18]],
      e: [[0, "open"], [470, "shut"], [720, "open"]],
      m: [[0, "o"], [470, "smile"]] } },
    wave: { dur: 1600, tr: {
      lean: [[0, 0], [220, -5], [460, 7, "o"], [1250, 6], [1600, 0]],
      sy: [[0, 1], [220, 0.95], [460, 1.04], [640, 1], [1600, 1]],
      aR: [[0, 18], [220, 6], [480, 150, "o"], [640, 118], [800, 152], [960, 118], [1120, 150], [1360, 30, "i"], [1600, 18]],
      aL: [[0, 18], [480, 26], [1600, 18]],
      m: [[0, "smile"], [320, "big"], [1350, "smile"]] } },
    nod: { dur: 950, tr: {
      sy: [[0, 1], [160, 1.04], [320, 0.9, "o"], [480, 1.03], [640, 0.93, "o"], [800, 1.01], [950, 1]],
      lean: [[0, 0], [320, 3], [950, 0]],
      e: [[0, "open"], [260, "happy"], [800, "open"]] } },
    sniff: { dur: 1700, tr: {
      lean: [[0, 0], [260, -4], [520, 11, "o"], [1350, 10], [1700, 0]],
      sy: [[0, 1], [520, 1], [610, 1.05], [700, 0.97], [790, 1.05], [880, 0.97], [970, 1.05], [1060, 1], [1700, 1]],
      lx: [[0, 0], [400, 1], [1300, 1], [1600, 0]], ly: [[0, 0], [400, 0.6], [1300, 0.6], [1600, 0]],
      m: [[0, "smile"], [460, "o"], [1150, "big"], [1550, "smile"]], o: [[0, 0.5]],
      e: [[0, "open"], [1100, "happy"], [1500, "open"]] } },
    peek: { dur: 1500, tr: {
      lean: [[0, 0], [280, -4], [600, 7, "o"], [1150, 6], [1500, 0]],
      sy: [[0, 1], [600, 1.04], [1500, 1]],
      lx: [[0, 0], [500, 1], [1150, 1], [1450, 0]], ly: [[0, 0], [500, 0.8], [1150, 0.8], [1450, 0]],
      m: [[0, "smile"], [520, "o"], [1150, "smile"]], o: [[0, 0.4]] } },
    yawn: { dur: 2300, tr: {
      sy: [[0, 1], [320, 0.93], [950, 1.14, "o"], [1550, 1.12], [1950, 0.95], [2300, 1]],
      aL: [[0, 18], [320, 6], [950, 150, "o"], [1550, 145], [1950, 12], [2300, 18]],
      aR: [[0, 18], [320, 6], [950, 150, "o"], [1550, 145], [1950, 12], [2300, 18]],
      lean: [[0, 0], [950, -3], [1550, 3], [2300, 0]],
      o: [[0, 0.2], [320, 0.3], [950, 1.8, "o"], [1550, 1.6], [1850, 0.2]],
      m: [[0, "smile"], [320, "o"], [1850, "smile"]],
      e: [[0, "open"], [380, "shut"], [1900, "half"], [2250, "open"]] } },
    cheer: { dur: 1450, tr: {
      y: [[0, 0], [220, 0], [300, -22, "i"], [560, -84, "o"], [810, 0, "i"], [1450, 0]],
      sy: [[0, 1], [220, 0.78], [300, 1.2, "o"], [560, 1], [790, 1.1, "i"], [880, 0.78, "o"], [1050, 1.06], [1450, 1]],
      aL: [[0, 18], [220, 4], [330, 165, "o"], [800, 150], [900, 120], [1200, 150], [1450, 18]],
      aR: [[0, 18], [220, 4], [330, 165, "o"], [800, 150], [900, 120], [1200, 150], [1450, 18]],
      m: [[0, "smile"], [250, "big"], [1350, "smile"]],
      e: [[0, "open"], [250, "happy"], [1350, "open"]] }, ev: [[330, "stars"]] },
    heart: { dur: 1550, tr: {
      lean: [[0, 0], [320, -9], [560, 9, "o"], [920, 6], [1550, 0]],
      sy: [[0, 1], [320, 1.04], [560, 0.94, "o"], [800, 1.02], [1150, 1]],
      aR: [[0, 18], [320, 70], [560, 110, "o"], [920, 34], [1550, 18]],
      m: [[0, "smile"], [260, "kiss"], [900, "big"], [1450, "smile"]],
      e: [[0, "open"], [260, "shut"], [600, "happy"], [1350, "open"]] }, ev: [[560, "heart"]] },
    bounce: { dur: 1300, tr: {
      y: [[0, 0], [150, 0], [300, -38, "o"], [450, 0, "i"], [600, 0], [750, -38, "o"], [900, 0, "i"], [1300, 0]],
      sy: [[0, 1], [150, 0.85], [220, 1.12, "o"], [300, 1], [430, 1.05, "i"], [480, 0.84, "o"], [600, 0.88], [670, 1.12, "o"], [750, 1], [880, 1.05, "i"], [930, 0.82, "o"], [1100, 1.04], [1300, 1]],
      aL: [[0, 18], [300, 100, "o"], [450, 24], [750, 100, "o"], [900, 24], [1300, 18]],
      aR: [[0, 18], [300, 30], [450, 100, "o"], [750, 30], [900, 100, "o"], [1300, 18]],
      m: [[0, "smile"], [200, "big"], [1100, "smile"]] } }
  };

  var tpl = $("#pipTpl"), rigs = [], raf = 0, last = 0;
  var ptr = { x: 0, y: 0, t: -1e9 };
  addEventListener("pointermove", function (e) { ptr.x = e.clientX; ptr.y = e.clientY; ptr.t = performance.now(); }, { passive: true });
  addEventListener("pointerdown", function (e) { ptr.x = e.clientX; ptr.y = e.clientY; ptr.t = performance.now(); }, { passive: true });

  function T(el, v) { el.setAttribute("transform", v); }
  function f(n) { return Math.round(n * 100) / 100; }
  function clamp(v, a, b) { return v < a ? a : v > b ? b : v; }

  function Rig(host) {
    var svg = tpl.content.firstElementChild.cloneNode(true);
    host.textContent = ""; host.appendChild(svg);
    var q = function (s) { return svg.querySelector(s); };
    this.host = host; this.fx = host.parentNode.querySelector(".fx");
    this.P = {
      sh: q(".p-sh"), root: q(".p-root"), sq: q(".p-sq"), sp: q(".p-sp"), lv: q(".p-lv"),
      aL: q(".p-al"), aR: q(".p-ar"), belly: q(".p-belly"), face: q(".p-face"),
      open: q(".p-open"), happy: q(".p-happy"), shut: q(".p-shut"),
      eyes: $$(".p-eye", svg), pu: $$(".p-pu", svg),
      m: { smile: q(".m-smile"), big: q(".m-big"), o: q(".m-o"), kiss: q(".m-kiss") }
    };
    this.c = {}; this.act = null; this.on = false; this.rect = null;
    this.s = 0; this.vs = 0; this.lf = 0; this.vlf = 0; this.b = 0; this.vb = 0; this.fy = 0; this.vfy = 0;
    this.py = 0; this.pvy = 0; this.pl = 0; this.pvl = 0; this.fresh = true;
    this.blinkAt = 1500 + Math.random() * 2000; this.blink0 = -1;
    this.lx = 0; this.ly = 0; this.tx = 0; this.ty = 0; this.sacAt = 0;
    this.lastM = this.lastE = "";
    this.step(0, 0);
  }
  Rig.prototype.play = function (name, done) {
    if (reduce) { if (done) done(); return; }
    var d = A[name]; if (!d) return;
    this.act = { d: d, t0: -1, done: done, ev: (d.ev || []).map(function (e) { return { t: e[0], n: e[1] }; }) };
    kick();
  };
  Rig.prototype.step = function (dt, now) {
    var c = this.c, k, a = this.act, P = this.P, self = this;
    for (k in REST) c[k] = REST[k];
    var lx = null, ly = null;
    if (a) {
      if (a.t0 < 0) a.t0 = now;
      var t = now - a.t0;
      if (t >= a.d.dur) { this.act = null; if (a.done) a.done(); }
      else {
        for (k in a.d.tr) { var v = sample(a.d.tr[k], t); if (k === "lx") lx = v; else if (k === "ly") ly = v; else c[k] = v; }
        a.ev.forEach(function (e) { if (!e.f && t >= e.t) { e.f = 1; self.burst(e.n); } });
      }
    }
    // secondary action: breathing
    var sy = c.sy * (1 + 0.016 * Math.sin(now / 3200 * 6.283));
    var sx = 1 / sy; // volume kept
    // blinks (sometimes doubled)
    if (now > this.blinkAt) { this.blink0 = now; this.blinkAt = now + (Math.random() < 0.2 ? 280 : 2300 + Math.random() * 3200); }
    var bt = (now - this.blink0) / 150, bs = bt >= 0 && bt < 1 ? Math.max(0.08, 1 - Math.sin(Math.PI * bt)) : 1;
    if (c.e === "half") bs *= 0.45;
    // eye darts: toward the pointer, or quick saccades around
    var r = this.rect;
    if (lx !== null) { this.tx = lx * (this.host.dataset.dir === "-1" ? -1 : 1); this.ty = ly; }
    else if (r && now - ptr.t < 2500) {
      this.tx = clamp((ptr.x - (r.left + r.width / 2)) / (r.width * 1.5), -1, 1);
      this.ty = clamp((ptr.y - (r.top + r.height * 0.4)) / (r.height * 1.5), -1, 1);
    } else if (now > this.sacAt) {
      this.sacAt = now + 900 + Math.random() * 2400;
      this.tx = Math.random() * 1.6 - 0.8; this.ty = Math.random() * 0.8 - 0.3;
    }
    var kk = Math.min(1, dt * 20);
    this.lx += (this.tx - this.lx) * kk; this.ly += (this.ty - this.ly) * kk;

    // follow-through: damped springs driven by the body's motion
    if (dt > 0) {
      var vy = (c.y - this.py) / dt, vl = (c.lean - this.pl) / dt;
      var ay = this.fresh ? 0 : clamp((vy - this.pvy) / dt, -9000, 9000);
      var al = this.fresh ? 0 : clamp((vl - this.pvl) / dt, -6000, 6000);
      this.fresh = false; this.py = c.y; this.pvy = vy; this.pl = c.lean; this.pvl = vl;
      var n = Math.ceil(dt * 240), h = dt / n;
      for (var i = 0; i < n; i++) {
        this.vs += (160 * (-c.lean * 0.2 - this.s) - 11 * this.vs + ay * 0.42 - al * 0.5) * h; this.s += this.vs * h;
        this.vlf += (110 * (this.s - this.lf) - 8 * this.vlf) * h; this.lf += this.vlf * h;
        this.vb += (320 * -this.b - 15 * this.vb - ay * 0.004) * h; this.b += this.vb * h;
        this.vfy += (260 * -this.fy - 16 * this.vfy - ay * 0.0025) * h; this.fy += this.vfy * h;
      }
      this.s = clamp(this.s, -40, 40); this.lf = clamp(this.lf, -50, 50);
      this.b = clamp(this.b, -7, 7); this.fy = clamp(this.fy, -6, 6);
    }
    // render (transforms + opacity only)
    var air = Math.min(0.6, -c.y / 240);
    T(P.sh, "translate(" + f(c.x) + " 0) scale(" + f(1 - air) + " " + f(1 - air) + ")");
    P.sh.style.opacity = f(1 - air);
    T(P.root, "translate(" + f(c.x) + " " + f(c.y) + ") rotate(" + f(c.lean) + ")");
    T(P.sq, "scale(" + f(sx) + " " + f(sy) + ")");
    T(P.sp, "translate(0 " + f(-146 * sy) + ") rotate(" + f(this.s) + ")");
    T(P.lv, "translate(0 -30) rotate(" + f(this.lf - this.s) + ")");
    T(P.aL, "translate(-60 -66) rotate(" + f(c.aL) + ")");
    T(P.aR, "translate(60 -66) rotate(" + f(-c.aR) + ")");
    T(P.belly, "translate(0 " + f(this.b) + ")");
    T(P.face, "translate(0 " + f(this.fy) + ")");
    for (var j = 0; j < 2; j++) {
      var cx = j ? 24 : -24;
      T(P.eyes[j], "translate(" + cx + " -96) scale(1 " + f(bs) + ") translate(" + -cx + " 96)");
      T(P.pu[j], "translate(" + f(this.lx * 5) + " " + f(this.ly * 4) + ")");
    }
    if (c.e !== this.lastE) {
      this.lastE = c.e;
      P.open.setAttribute("opacity", c.e === "open" || c.e === "half" ? 1 : 0);
      P.happy.setAttribute("opacity", c.e === "happy" ? 1 : 0);
      P.shut.setAttribute("opacity", c.e === "shut" ? 1 : 0);
    }
    if (c.m !== this.lastM) {
      this.lastM = c.m;
      for (k in P.m) P.m[k].setAttribute("opacity", k === c.m ? 1 : 0);
    }
    if (c.m === "o") T(P.m.o, "translate(0 -68) scale(" + f(Math.max(0.2, c.o)) + ")");
  };
  Rig.prototype.burst = function (kind) {
    var fx = this.fx; if (!fx) return;
    if (kind === "heart") {
      var hs = ["💗", "💕", "❤️"];
      for (var k = 0; k < 3; k++) (function (k) {
        setTimeout(function () {
          var s = document.createElement("span"), i = document.createElement("i");
          s.className = "ht"; i.textContent = hs[k]; s.appendChild(i);
          s.style.fontSize = (1.2 + k * 0.25) + "rem";
          s.addEventListener("animationend", function (e) { if (e.target === s) s.remove(); });
          fx.appendChild(s);
        }, k * 170);
      })(k);
    } else if (kind === "stars") {
      for (var n = 0; n < 7; n++) {
        var st = document.createElement("i"), ang = -Math.PI * (0.1 + 0.8 * n / 6);
        st.className = "st"; st.textContent = n % 2 ? "✦" : "★";
        st.style.setProperty("--dx", Math.round(Math.cos(ang) * 90) + "px");
        st.style.setProperty("--dy", Math.round(Math.sin(ang) * 80) + "px");
        st.addEventListener("animationend", function () { this.remove(); });
        fx.appendChild(st);
      }
    }
  };

  function frame(now) {
    raf = 0;
    var dt = last ? Math.min(0.05, (now - last) / 1000) : 0; last = now;
    var any = false;
    rigs.forEach(function (r) { if (r.on) r.rect = r.host.getBoundingClientRect(); });   // reads first
    rigs.forEach(function (r) { if (r.on) { r.step(dt, now); any = true; } });           // then writes
    if (any && !document.hidden) raf = requestAnimationFrame(frame); else last = 0;
  }
  function kick() { if (!raf && !reduce && !document.hidden) { last = 0; raf = requestAnimationFrame(frame); } }
  document.addEventListener("visibilitychange", function () { if (!document.hidden) kick(); });

  function make(host) { if (!tpl || !tpl.content || !host) return null; var r = new Rig(host); rigs.push(r); return r; }
  function watch(rig, el, onEnter) {
    if (!rig) return;
    var o = io(function (es) {
      var vis = es[es.length - 1].isIntersecting;
      if (vis && !rig.on && onEnter) onEnter();
      rig.on = vis; if (vis) { rig.fresh = true; kick(); }
    }, { threshold: 0.05 });
    if (o) o.observe(el); else { rig.on = true; kick(); }
  }

  /* hero Pip: drops in with a soft landing, waves; tap = hop */
  var heroRig = make($(".hero .pip-host")), btn = $("#pipBtn"), say = $("#pipSay"), hero = $(".hero");
  var lines = ["Hi! I'm Pip 👋", "Drink some water! 💧", "You're doing great ✨", "Lunch time? 🍛", "Love you both 💗", "Let's stretch! 🏃"], li = 0, entered = false;
  watch(heroRig, $(".hero-pip"), function () {
    if (entered) return; entered = true;
    heroRig.play("drop", function () { setTimeout(function () { heroRig.play("wave"); }, 250); });
  });
  if (btn) btn.addEventListener("click", function () {
    li = (li + 1) % lines.length; say.textContent = lines[li];
    say.classList.remove("again"); void say.offsetWidth; say.classList.add("again");
    if (heroRig) heroRig.play(li % 3 === 2 ? "cheer" : li % 3 === 1 ? "heart" : "hop");
  });
  var idle = ["wave", "nod", "peek", "hop"];
  setInterval(function () {
    if (heroRig && heroRig.on && !heroRig.act && !document.hidden) heroRig.play(idle[Math.floor(Math.random() * idle.length)]);
  }, 7500);

  /* bottom Pip waves when you arrive */
  var getRig = make($(".get .pip-host"));
  watch(getRig, $(".get-pip"), function () { setTimeout(function () { getRig.play("wave"); }, 300); });

  /* companion Pip: appears after the hero, reacts to each feature section */
  var guide = $(".guide"), gRig = make($(".guide .pip-host")), gBub = $(".g-bub"), bubT;
  if (gRig) gRig.host.dataset.dir = "-1";
  var heroIn = true, getIn = false, cur = null;
  function guideState() {
    var show = !heroIn && !getIn;
    if (show === guide.classList.contains("show")) return;
    guide.classList.toggle("show", show);
    if (gRig) { gRig.on = show; if (show) { gRig.fresh = true; kick(); } }
    if (show && cur) react(cur, true);
  }
  function react(sec, force) {
    if (!force && sec === cur) return;
    cur = sec;
    if (!guide.classList.contains("show")) return;
    gBub.textContent = sec.getAttribute("data-say") || "";
    gBub.classList.add("on"); clearTimeout(bubT);
    bubT = setTimeout(function () { gBub.classList.remove("on"); }, 3600);
    if (gRig) gRig.play(sec.getAttribute("data-act") || "nod");
  }
  if (hasIO && guide) {
    io(function (es) { heroIn = es[0].isIntersecting; guideState(); }, { threshold: 0.15 }).observe(hero);
    io(function (es) { getIn = es[0].isIntersecting; guideState(); }, { threshold: 0.1 }).observe($(".get"));
    var secIO = io(function (es) { es.forEach(function (e) { if (e.isIntersecting) react(e.target); }); }, { rootMargin: "-42% 0px -42% 0px" });
    $$(".sec[data-act]").forEach(function (s) { secIO.observe(s); });
    $(".guide .pip-wrap").addEventListener("click", function () { if (gRig) gRig.play("hop"); });
  }

  /* ---- buttons: show the install note; version from version.json v2 (quiet on failure) ---- */
  $$(".dl").forEach(function (b) {
    b.addEventListener("click", function (e) {
      e.preventDefault();
      $$(".dl-note").forEach(function (n) { n.hidden = false; n.classList.remove("pop"); void n.offsetWidth; n.classList.add("pop"); });
      var row = b.closest(".dl-row"), note = row && row.nextElementSibling;
      if (note && note.classList.contains("dl-note") && note.scrollIntoView) note.scrollIntoView({ behavior: reduce ? "auto" : "smooth", block: "nearest" });
    });
  });
  if (window.fetch) {
    fetch("version.json", { cache: "no-cache" }).then(function (r) { return r.ok ? r.json() : null; }).then(function (j) {
      ["raiyan", "afra"].forEach(function (app) {
        var o = (j && j.v2 && j.v2[app]) || {}, v = o.versionName || "";
        $$('.dl[data-app="' + app + '"] .dl-meta').forEach(function (el) { el.textContent = v ? "Android · v" + v : "Android"; });
      });
    }).catch(function () {});
  }
})();
