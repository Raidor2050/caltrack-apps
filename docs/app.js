(function () {
  "use strict";
  var doc = document.documentElement;
  doc.classList.add("js");
  var reduce = window.matchMedia && matchMedia("(prefers-reduced-motion: reduce)").matches;
  var $ = function (s, r) { return (r || document).querySelector(s); };
  var $$ = function (s, r) { return Array.prototype.slice.call((r || document).querySelectorAll(s)); };

  /* ---- nav shadow ---- */
  var nav = $(".nav"), ticking = false;
  function onScroll() {
    if (ticking) return; ticking = true;
    requestAnimationFrame(function () { nav.classList.toggle("scrolled", scrollY > 8); ticking = false; });
  }
  addEventListener("scroll", onScroll, { passive: true }); onScroll();

  /* ---- reveals ---- */
  $$(".grid, .steps").forEach(function (list) {
    $$(".reveal", list).forEach(function (el, k) { el.style.setProperty("--d", (k % 4) * 0.08 + "s"); });
  });
  if ("IntersectionObserver" in window && !reduce) {
    var io = new IntersectionObserver(function (es) {
      es.forEach(function (e) { if (e.isIntersecting) { e.target.classList.add("in"); io.unobserve(e.target); } });
    }, { rootMargin: "0px 0px -8% 0px", threshold: 0.12 });
    $$(".reveal").forEach(function (el) { io.observe(el); });
  } else {
    $$(".reveal").forEach(function (el) { el.classList.add("in"); });
  }

  /* ---- Pip: eyes follow, tap = hop + heart eyes ---- */
  var pip = $(".pip"), btn = $("#pipBtn"), say = $("#pipSay");
  var lines = ["Hi! I'm Pip 👋", "Drink some water! 💧", "You're doing great ✨", "Lunch time? 🍛", "Love you both 💗", "Let's stretch! 🏃"];
  var li = 0, loveT;
  function love(ms) {
    pip.classList.add("love"); clearTimeout(loveT);
    loveT = setTimeout(function () { pip.classList.remove("love"); }, ms || 1600);
  }
  btn.addEventListener("click", function () {
    li = (li + 1) % lines.length; say.textContent = lines[li];
    say.classList.remove("again"); void say.offsetWidth; say.classList.add("again");
    if (!reduce) { pip.classList.remove("jump"); void pip.getBoundingClientRect(); pip.classList.add("jump"); }
    love(1800);
  });
  pip.addEventListener("animationend", function (e) { if (e.animationName === "jump") pip.classList.remove("jump"); });
  if (!reduce) {
    setInterval(function () { if (!document.hidden) love(1500); }, 7000);
    var pupils = $$(".pupil", pip), pending = null, queued = false;
    addEventListener("pointermove", function (e) {
      pending = e; if (queued) return; queued = true;
      requestAnimationFrame(function () {
        queued = false;
        var r = pip.getBoundingClientRect(), ev = pending;
        if (!ev || !r.width || r.bottom < 0) return;
        var dx = (ev.clientX - (r.left + r.width / 2)) / innerWidth, dy = (ev.clientY - (r.top + r.height * 0.45)) / innerHeight;
        var t = "translate(" + Math.max(-1, Math.min(1, dx * 2)) * 5 + "px," + Math.max(-1, Math.min(1, dy * 2)) * 5 + "px)";
        pupils.forEach(function (p) { p.style.transform = t; });
      });
    }, { passive: true });
  }

  /* ---- phone demo ---- */
  var scenes = $$(".scene"), dots = $$(".dots i"), steps = $$("#demoSteps li"), demo = $(".demo");
  var cur = 0, timer = null, visible = false, DUR = 4200;
  demo.style.setProperty("--dur", DUR + "ms");
  function show(i) {
    scenes[cur].classList.remove("on"); scenes[cur].classList.add("out");
    var old = scenes[cur]; setTimeout(function () { old.classList.remove("out"); }, 600);
    cur = i;
    [scenes, dots, steps].forEach(function (list) { list.forEach(function (el, k) { el.classList.toggle("on", k === i); }); });
    if (i === 3) hearts($("#phoneHearts"), 14);
  }
  function loop() { clearTimeout(timer); if (reduce || !visible || document.hidden) return; timer = setTimeout(function () { show((cur + 1) % scenes.length); loop(); }, DUR); }
  steps.forEach(function (li, k) {
    $("button", li).addEventListener("click", function () { if (k !== cur) show(k); loop(); });
  });
  if (reduce) demo.classList.add("paused");
  if ("IntersectionObserver" in window) {
    new IntersectionObserver(function (es) { visible = es[0].isIntersecting; loop(); }, { threshold: 0.25 }).observe($("#phone"));
  } else { visible = true; loop(); }
  document.addEventListener("visibilitychange", loop);

  function hearts(box, n) {
    if (reduce || !box) return;
    var em = ["❤️", "💗", "💕", "💖", "💞"], w = box.clientWidth || 260;
    for (var k = 0; k < n; k++) (function (k) {
      setTimeout(function () {
        var h = document.createElement("i");
        h.textContent = em[k % em.length];
        h.style.left = (Math.random() * (w - 30)) + "px";
        h.style.fontSize = (16 + Math.random() * 18) + "px";
        h.style.setProperty("--x", (Math.random() * 80 - 40) + "px");
        h.style.setProperty("--r", (Math.random() * 60 - 30) + "deg");
        h.style.setProperty("--s", (0.8 + Math.random() * 0.8).toFixed(2));
        h.style.setProperty("--t", (2.2 + Math.random() * 1.6).toFixed(2) + "s");
        h.addEventListener("animationend", function () { h.remove(); });
        box.appendChild(h);
      }, 500 + k * 140);
    })(k);
  }

  /* ---- duo: nudges flying between the two apps ---- */
  var duo = $("#duo"), flyers = $("#flyers"), duoOn = false, duoT = null;
  var msgs = [
    { e: "❤️", to: "a", t: "Raiyan sent you ❤️" },
    { e: "💧", to: "r", t: "Afra says: drink water 💧" },
    { e: "🍛", to: "a", t: "Raiyan: did you eat lunch? 🍛" },
    { e: "💗", to: "r", t: "Afra sent you ❤️" },
    { e: "🏃", to: "a", t: "Raiyan: stretch break? 🏃" }
  ], mi = 0;
  function fly() {
    var m = msgs[mi++ % msgs.length], w = flyers.clientWidth - 28;
    var f = document.createElement("i");
    f.textContent = m.e; f.style.setProperty("--w", w + "px");
    f.className = m.to === "a" ? "go-r" : "go-l";
    f.addEventListener("animationend", function () {
      f.remove();
      var toast = $('.mp-toast[data-side="' + m.to + '"]', duo);
      toast.textContent = m.t; toast.classList.add("show");
      setTimeout(function () { toast.classList.remove("show"); }, 1700);
    });
    flyers.appendChild(f);
  }
  function duoLoop() { clearTimeout(duoT); if (!duoOn || document.hidden) return; fly(); duoT = setTimeout(duoLoop, 2600); }
  if (!reduce && "IntersectionObserver" in window) {
    new IntersectionObserver(function (es) { duoOn = es[0].isIntersecting; duoLoop(); }, { threshold: 0.3 }).observe(duo);
    document.addEventListener("visibilitychange", duoLoop);
  } else if (reduce) {
    var t = $('.mp-toast[data-side="a"]', duo); t.textContent = msgs[0].t; t.classList.add("show");
  }

  /* ---- version + size from version.json (quiet on failure) ---- */
  function mb(bytes) { return (bytes / 1048576).toFixed(1) + " MB"; }
  function setMeta(app, v, size) {
    var bits = ["Android APK"];
    if (v) bits.push("v" + v);
    if (size) bits.push(mb(size));
    $$('.dl[data-app="' + app + '"] .dl-meta').forEach(function (el) { el.textContent = bits.join(" · "); });
  }
  if (window.fetch) {
    fetch("version.json", { cache: "no-cache" }).then(function (r) { return r.ok ? r.json() : null; }).then(function (j) {
      ["raiyan", "afra"].forEach(function (app) {
        var o = (j && j[app]) || {}, v = o.versionName || "", size = +(o.size || o.sizeBytes || 0);
        var apk = $('.dl[data-app="' + app + '"]').getAttribute("href");
        if (size) { setMeta(app, v, size); return; }
        setMeta(app, v, 0);
        fetch(apk, { method: "HEAD", cache: "no-cache" }).then(function (r) {
          var len = r.ok && +r.headers.get("content-length");
          if (len) setMeta(app, v, len);
        }).catch(function () {});
      });
    }).catch(function () {});
  }
})();
