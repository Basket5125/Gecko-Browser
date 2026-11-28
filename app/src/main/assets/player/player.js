/*
 * Built-in video player. When a real video (not a short muted loop) starts playing, a
 * small "Player" button appears; it opens the page's own <video> element in a simple
 * full-screen player:
 *   tap            show / hide the controls
 *   double tap     left / right: back / forward 10 s (keep tapping to add more),
 *                  middle: play / pause
 *   hold           play at 2x while held
 *   drag the bar   seek (applied when released, cheap on slow phones)
 * The element itself is moved into the player (so MSE / blob streams keep working and
 * nothing is downloaded twice) and put back where it was on close.
 */
(function () {
  'use strict';
  if (window.__gbPlayerLoaded) {
    return;
  }
  window.__gbPlayerLoaded = true;

  // The whole browser UI is English.
  var T = {open: 'Player', close: 'Close', live: 'LIVE', speed: 'Speed', loading: 'Loading…'};
  var SPEEDS = [1, 1.25, 1.5, 2, 0.75];
  var SEEK_STEP = 10;

  var ICON = {
    open: '<svg viewBox="0 0 24 24"><path d="M4 5h16a1 1 0 0 1 1 1v12a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1zm1 2v10h14V7H5zm5 2l5 3-5 3V9z"/></svg>',
    close: '<svg viewBox="0 0 24 24"><path d="M6.4 5L12 10.6 17.6 5 19 6.4 13.4 12 19 17.6 17.6 19 12 13.4 6.4 19 5 17.6 10.6 12 5 6.4z"/></svg>',
    play: '<svg class="gb-i-play" viewBox="0 0 24 24"><path d="M8 5.5v13l10.5-6.5z"/></svg>',
    pause: '<svg class="gb-i-pause" viewBox="0 0 24 24"><path d="M7 5h3.5v14H7zM13.5 5H17v14h-3.5z"/></svg>',
    back: '<svg viewBox="0 0 24 24"><path d="M12 5V2L7 6l5 4V7a6 6 0 1 1-6 6H4a8 8 0 1 0 8-8z"/><text x="12" y="16.2" text-anchor="middle">10</text></svg>',
    fwd: '<svg viewBox="0 0 24 24"><path d="M12 5V2l5 4-5 4V7a6 6 0 1 0 6 6h2a8 8 0 1 1-8-8z"/><text x="12" y="16.2" text-anchor="middle">10</text></svg>'
  };

  var button = null;
  var buttonVideo = null;
  var buttonTimer = 0;
  var player = null;

  function el(tag, cls, html) {
    var e = document.createElement(tag);
    if (cls) {
      e.className = cls;
    }
    if (html) {
      e.innerHTML = html;
    }
    return e;
  }

  function fmt(s) {
    if (!isFinite(s) || s < 0) {
      s = 0;
    }
    s = Math.floor(s);
    var h = Math.floor(s / 3600);
    var m = Math.floor(s / 60) % 60;
    var sec = s % 60;
    var mm = h ? (m < 10 ? '0' + m : '' + m) : '' + m;
    return (h ? h + ':' : '') + mm + ':' + (sec < 10 ? '0' + sec : sec);
  }

  function quietly(promise) {
    if (promise && typeof promise.then === 'function') {
      promise.then(null, function () {});
    }
  }

  /** A video worth offering the player for: visible, not a short clip or muted loop. */
  function candidate(v) {
    if (!v || v.tagName !== 'VIDEO' || !v.isConnected) {
      return false;
    }
    var d = v.duration;
    if (isFinite(d) && d > 0 && d < 20) {
      return false;
    }
    if (v.loop && v.muted) {
      return false;
    }
    var r = v.getBoundingClientRect();
    return r.width >= 120 && r.height >= 68;
  }

  /* ---------------- "Player" button ---------------- */

  function showButton(v) {
    if (player || !candidate(v)) {
      return;
    }
    if (!button) {
      button = el('div', '', ICON.open + '<span>' + T.open + '</span>');
      button.id = 'gb-player-button';
      button.addEventListener('click', function (e) {
        e.preventDefault();
        e.stopPropagation();
        if (buttonVideo) {
          open(buttonVideo);
        }
      }, true);
    }
    if (!button.isConnected) {
      document.documentElement.appendChild(button);
    }
    buttonVideo = v;
    button.className = 'gb-show';
    clearTimeout(buttonTimer);
    buttonTimer = setTimeout(hideButton, 6000);
  }

  function hideButton() {
    clearTimeout(buttonTimer);
    if (button) {
      button.className = '';
    }
  }

  document.addEventListener('play', function (e) {
    showButton(e.target);
  }, true);

  // Touching a playing video brings the button back.
  document.addEventListener('touchstart', function (e) {
    if (player || !e.touches || !e.touches.length) {
      return;
    }
    var x = e.touches[0].clientX;
    var y = e.touches[0].clientY;
    var videos = document.getElementsByTagName('video');
    for (var i = 0; i < videos.length; i++) {
      var v = videos[i];
      if (!v.paused && candidate(v)) {
        var r = v.getBoundingClientRect();
        if (x >= r.left && x <= r.right && y >= r.top && y <= r.bottom) {
          showButton(v);
          return;
        }
      }
    }
  }, {capture: true, passive: true});

  /* ---------------- Player ---------------- */

  var VIDEO_STYLE = {
    'position': 'absolute', 'left': '0', 'top': '0', 'right': 'auto', 'bottom': 'auto',
    'width': '100%', 'height': '100%', 'max-width': 'none', 'max-height': 'none',
    'min-width': '0', 'min-height': '0', 'margin': '0', 'padding': '0', 'border': '0',
    'border-radius': '0', 'transform': 'none', 'object-fit': 'contain', 'display': 'block',
    'visibility': 'visible', 'opacity': '1', 'z-index': '0', 'background': '#000',
    'clip-path': 'none', 'filter': 'none'
  };

  function open(v) {
    if (player || !v || !v.isConnected || !v.parentNode) {
      return;
    }
    hideButton();
    var wasPlaying = !v.paused;
    var p = {
      video: v,
      placeholder: document.createComment('gb-player'),
      style: v.getAttribute('style'),
      controls: v.hasAttribute('controls'),
      seekSide: 0,
      seekTotal: 0,
      seekUntil: 0,
      hideTimer: 0,
      bubbleTimer: 0,
      dragging: false,
      dragFrac: 0,
      holdRate: 0,
      listeners: []
    };
    player = p;

    var root = el('div');
    root.id = 'gb-player';
    var stage = el('div', 'gb-stage');
    var tap = el('div', 'gb-tap');
    var left = el('div', 'gb-bubble gb-left');
    var right = el('div', 'gb-bubble gb-right');
    var spin = el('div', 'gb-spin');
    spin.textContent = T.loading;
    var rate = el('div', 'gb-rate', '2× ▶▶');
    var ui = el('div', 'gb-ui');

    var top = el('div', 'gb-top');
    var closeBtn = el('button', 'gb-btn gb-close', ICON.close);
    closeBtn.setAttribute('aria-label', T.close);
    var title = el('div', 'gb-title');
    title.textContent = document.title || '';
    var speedBtn = el('button', 'gb-btn gb-speed');
    speedBtn.setAttribute('aria-label', T.speed);
    top.appendChild(closeBtn);
    top.appendChild(title);
    top.appendChild(speedBtn);

    var bottom = el('div', 'gb-bottom');
    var seek = el('div', 'gb-seek');
    var transport = el('div', 'gb-transport');
    var backBtn = el('button', 'gb-btn gb-skip', ICON.back);
    var playBtn = el('button', 'gb-btn gb-play', ICON.play + ICON.pause);
    var fwdBtn = el('button', 'gb-btn gb-skip', ICON.fwd);
    transport.appendChild(backBtn);
    transport.appendChild(playBtn);
    transport.appendChild(fwdBtn);
    var cur = el('div', 'gb-time');
    var track = el('div', 'gb-track');
    var buffered = el('div', 'gb-buffered');
    var fill = el('div', 'gb-fill');
    var thumb = el('div', 'gb-thumb');
    var rest = el('div', 'gb-time gb-rest');
    track.appendChild(buffered);
    track.appendChild(fill);
    track.appendChild(thumb);
    seek.appendChild(cur);
    seek.appendChild(track);
    seek.appendChild(rest);
    bottom.appendChild(seek);
    bottom.appendChild(transport);

    ui.appendChild(top);
    ui.appendChild(bottom);
    root.appendChild(stage);
    root.appendChild(tap);
    root.appendChild(left);
    root.appendChild(right);
    root.appendChild(spin);
    root.appendChild(rate);
    root.appendChild(ui);
    p.root = root;

    // Move the page's video into the player.
    v.parentNode.insertBefore(p.placeholder, v);
    stage.appendChild(v);
    v.removeAttribute('controls');
    for (var name in VIDEO_STYLE) {
      v.style.setProperty(name, VIDEO_STYLE[name], 'important');
    }
    document.documentElement.appendChild(root);
    if (wasPlaying && v.paused) {
      quietly(v.play());
    }

    /* ---- rendering ---- */

    function duration() {
      return v.duration;
    }

    function setStyle(node, name, value) {
      node.style.setProperty(name, value, 'important');
    }

    function render() {
      var d = duration();
      var live = !isFinite(d);
      root.classList.toggle('gb-paused', v.paused);
      root.classList.toggle('gb-ended', v.ended);
      if (!root.classList.contains('gb-ui-on')) {
        return; // nothing visible to update
      }
      root.classList.toggle('gb-live', live);
      speedBtn.textContent = (p.holdRate ? p.holdRate : v.playbackRate) + '×';
      if (live) {
        cur.textContent = T.live;
        rest.textContent = '';
        return;
      }
      var t = p.dragging ? p.dragFrac * d : v.currentTime;
      var frac = d > 0 ? Math.min(1, Math.max(0, t / d)) : 0;
      cur.textContent = fmt(t);
      rest.textContent = '-' + fmt(d - t);
      setStyle(fill, 'width', (frac * 100) + '%');
      setStyle(thumb, 'left', (frac * 100) + '%');
      var b = 0;
      for (var i = 0; i < v.buffered.length; i++) {
        if (v.buffered.start(i) <= v.currentTime + 0.5) {
          b = Math.max(b, v.buffered.end(i));
        }
      }
      setStyle(buffered, 'width', (d > 0 ? Math.min(100, b / d * 100) : 0) + '%');
    }

    /** "Loading" label: only while playback is actually stalled waiting for data. */
    function setSpinner(on) {
      root.classList.toggle('gb-loading', on && !v.paused && !v.ended);
    }

    function listen(target, type, fn, opts) {
      target.addEventListener(type, fn, opts || false);
      p.listeners.push([target, type, fn, opts || false]);
    }

    ['timeupdate', 'durationchange', 'progress', 'play', 'pause', 'ratechange', 'seeked']
        .forEach(function (type) {
          listen(v, type, render);
        });
    listen(v, 'waiting', function () { setSpinner(true); });
    listen(v, 'seeking', function () { setSpinner(true); });
    listen(v, 'playing', function () { setSpinner(false); });
    listen(v, 'seeked', function () { setSpinner(false); });
    listen(v, 'canplay', function () { setSpinner(false); });
    listen(v, 'pause', function () { setSpinner(false); showUi(); });
    listen(v, 'ended', function () { setSpinner(false); showUi(); });
    listen(v, 'timeupdate', function () {
      if (v.readyState >= 3) {
        setSpinner(false);
      }
    });
    listen(v, 'play', function () { scheduleHide(); });

    /* ---- controls visibility ---- */

    function showUi() {
      root.classList.add('gb-ui-on');
      render();
      scheduleHide();
    }

    function hideUi() {
      clearTimeout(p.hideTimer);
      root.classList.remove('gb-ui-on');
    }

    function scheduleHide() {
      clearTimeout(p.hideTimer);
      p.hideTimer = setTimeout(function () {
        if (!v.paused && !p.dragging) {
          hideUi();
        }
      }, 2500);
    }

    function toggleUi() {
      if (root.classList.contains('gb-ui-on')) {
        hideUi();
      } else {
        showUi();
      }
    }

    /* ---- actions ---- */

    function togglePlay() {
      if (v.paused) {
        quietly(v.play());
      } else {
        v.pause();
      }
    }

    function seekBy(delta) {
      var d = duration();
      if (!isFinite(d)) {
        return;
      }
      v.currentTime = Math.max(0, Math.min(d - 0.25, v.currentTime + delta));
    }

    function bubble(side, total) {
      var b = side < 0 ? left : right;
      b.textContent = side < 0 ? '« ' + total + ' s' : total + ' s »';
      left.classList.toggle('gb-on', side < 0);
      right.classList.toggle('gb-on', side > 0);
      clearTimeout(p.bubbleTimer);
      p.bubbleTimer = setTimeout(function () {
        left.classList.remove('gb-on');
        right.classList.remove('gb-on');
      }, 700);
    }

    /** Double tap (or a further tap right after one) on the left / right side. */
    function sideSeek(side) {
      var now = Date.now();
      if (p.seekSide !== side || now > p.seekUntil) {
        p.seekTotal = 0;
      }
      p.seekSide = side;
      p.seekTotal += SEEK_STEP;
      p.seekUntil = now + 800;
      seekBy(side * SEEK_STEP);
      bubble(side, p.seekTotal);
    }

    function sideOf(x) {
      var w = root.clientWidth || 1;
      return x < w * 0.4 ? -1 : x > w * 0.6 ? 1 : 0;
    }

    /* ---- gestures on the video area ---- */

    var g = {x: 0, y: 0, moved: false, lastTap: 0, lastX: 0, single: 0, hold: 0, holding: false,
      touchAt: 0};

    function holdStart() {
      g.holding = true;
      p.holdRate = v.playbackRate;
      v.playbackRate = 2;
      root.classList.add('gb-fast');
      render();
    }

    function holdEnd() {
      g.holding = false;
      v.playbackRate = p.holdRate || 1;
      p.holdRate = 0;
      root.classList.remove('gb-fast');
      render();
    }

    listen(tap, 'touchstart', function (e) {
      var t = e.changedTouches[0];
      g.x = t.clientX;
      g.y = t.clientY;
      g.moved = false;
      clearTimeout(g.hold);
      if (!v.paused) {
        g.hold = setTimeout(holdStart, 550);
      }
    }, {passive: true});

    listen(tap, 'touchmove', function (e) {
      var t = e.changedTouches[0];
      if (Math.abs(t.clientX - g.x) > 15 || Math.abs(t.clientY - g.y) > 15) {
        g.moved = true;
        clearTimeout(g.hold);
      }
    }, {passive: true});

    listen(tap, 'touchend', function (e) {
      clearTimeout(g.hold);
      e.preventDefault(); // no synthetic click
      g.touchAt = Date.now();
      if (g.holding) {
        holdEnd();
        return;
      }
      if (g.moved) {
        return;
      }
      var x = e.changedTouches[0].clientX;
      var now = Date.now();
      var side = sideOf(x);
      if (side !== 0 && side === p.seekSide && now <= p.seekUntil) {
        // Already seeking on this side: every further tap adds 10 s.
        clearTimeout(g.single);
        sideSeek(side);
        g.lastTap = 0;
        return;
      }
      if (now - g.lastTap < 300) {
        clearTimeout(g.single);
        g.lastTap = 0;
        if (side === 0) {
          togglePlay();
          showUi();
        } else {
          sideSeek(side);
        }
        return;
      }
      g.lastTap = now;
      g.lastX = x;
      clearTimeout(g.single);
      g.single = setTimeout(toggleUi, 300);
    }, {passive: false});

    listen(tap, 'touchcancel', function () {
      clearTimeout(g.hold);
      if (g.holding) {
        holdEnd();
      }
    }, {passive: true});

    // Mouse / keyboard fallback (no touch screen).
    listen(tap, 'click', function () {
      if (Date.now() - g.touchAt > 800) {
        toggleUi();
      }
    });
    listen(tap, 'dblclick', function (e) {
      var side = sideOf(e.clientX);
      if (side === 0) {
        togglePlay();
      } else {
        sideSeek(side);
      }
    });

    /* ---- buttons ---- */

    function onButton(btn, fn) {
      listen(btn, 'click', function (e) {
        e.preventDefault();
        e.stopPropagation();
        fn();
        showUi();
      });
    }

    onButton(closeBtn, close);
    onButton(playBtn, togglePlay);
    onButton(backBtn, function () { seekBy(-SEEK_STEP); });
    onButton(fwdBtn, function () { seekBy(SEEK_STEP); });
    onButton(speedBtn, function () {
      var i = SPEEDS.indexOf(v.playbackRate);
      v.playbackRate = SPEEDS[(i + 1) % SPEEDS.length];
    });

    /* ---- seek bar ---- */

    function fracAt(clientX) {
      var r = track.getBoundingClientRect();
      return r.width > 0 ? Math.min(1, Math.max(0, (clientX - r.left) / r.width)) : 0;
    }

    function dragStart(x) {
      if (!isFinite(duration())) {
        return;
      }
      p.dragging = true;
      p.dragFrac = fracAt(x);
      root.classList.add('gb-dragging');
      clearTimeout(p.hideTimer);
      render();
    }

    function dragMove(x) {
      if (p.dragging) {
        p.dragFrac = fracAt(x);
        render();
      }
    }

    function dragEnd() {
      if (!p.dragging) {
        return;
      }
      p.dragging = false;
      root.classList.remove('gb-dragging');
      v.currentTime = p.dragFrac * duration();
      scheduleHide();
    }

    listen(seek, 'touchstart', function (e) {
      if (e.target === cur || e.target === rest) {
        return;
      }
      e.preventDefault();
      dragStart(e.changedTouches[0].clientX);
    }, {passive: false});
    listen(seek, 'touchmove', function (e) {
      if (p.dragging) {
        e.preventDefault();
        dragMove(e.changedTouches[0].clientX);
      }
    }, {passive: false});
    listen(seek, 'touchend', function (e) {
      if (p.dragging) {
        e.preventDefault();
        dragEnd();
      }
    }, {passive: false});
    listen(track, 'mousedown', function (e) {
      dragStart(e.clientX);
    });
    listen(document, 'mousemove', function (e) {
      dragMove(e.clientX);
    });
    listen(document, 'mouseup', dragEnd);

    /* ---- full screen ---- */

    p.fullscreen = false;
    listen(document, 'fullscreenchange', function () {
      if (document.fullscreenElement === root) {
        p.fullscreen = true;
        if (v.videoWidth > v.videoHeight && screen.orientation && screen.orientation.lock) {
          quietly(screen.orientation.lock('landscape'));
        }
      } else if (p.fullscreen) {
        // Left full screen (Android back button): close the player too.
        close();
      }
    });
    if (root.requestFullscreen) {
      try {
        quietly(root.requestFullscreen());
      } catch (e) {
        // Not allowed here (e.g. a frame without allowfullscreen): stay a page overlay.
      }
    }

    setSpinner(v.readyState < 3 && !v.paused);
    render();
    showUi();
  }

  function close() {
    var p = player;
    if (!p) {
      return;
    }
    player = null;
    clearTimeout(p.hideTimer);
    clearTimeout(p.bubbleTimer);
    p.listeners.forEach(function (l) {
      l[0].removeEventListener(l[1], l[2], l[3]);
    });
    var v = p.video;
    if (p.holdRate) {
      v.playbackRate = p.holdRate;
    }
    var wasPlaying = !v.paused;
    if (document.fullscreenElement === p.root) {
      quietly(document.exitFullscreen());
    }
    if (screen.orientation && screen.orientation.unlock) {
      try {
        screen.orientation.unlock();
      } catch (e) {
        // Nothing was locked.
      }
    }
    // Give the element back to the page, exactly as it was.
    if (p.style === null) {
      v.removeAttribute('style');
    } else {
      v.setAttribute('style', p.style);
    }
    if (p.controls) {
      v.setAttribute('controls', '');
    }
    if (p.placeholder.parentNode) {
      p.placeholder.parentNode.replaceChild(v, p.placeholder);
      if (wasPlaying && v.paused) {
        quietly(v.play());
      }
    } else {
      // The page replaced that part of itself meanwhile; the old element has no home.
      v.pause();
      if (v.parentNode) {
        v.parentNode.removeChild(v);
      }
    }
    if (p.root.parentNode) {
      p.root.parentNode.removeChild(p.root);
    }
  }
})();
