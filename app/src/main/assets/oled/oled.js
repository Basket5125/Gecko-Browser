/*
 * OLED theme: dark-but-not-black page backgrounds (#0f0f0f, #121212, #181818, #202124...)
 * become pure black, so those pixels switch off on OLED screens.
 *
 * Only flat background colours are changed; images and gradients are left alone.
 * Lighter dark surfaces (cards such as #272727) and semi-transparent ones (chips, hover
 * tints) stay as they are so they remain visible against the black page.
 */
(function () {
  'use strict';
  var MAX_CHANNEL = 36; // every channel <= 0x24 counts as "near black"
  var COLOR = /^rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?\)$/;
  var queue = [];
  var scheduled = false;

  function parse(value) {
    var m = COLOR.exec(value);
    return m ? [+m[1], +m[2], +m[3], m[4] === undefined ? 1 : parseFloat(m[4])] : null;
  }

  function fix(el) {
    if (!el || el.nodeType !== 1 || !el.isConnected) {
      return;
    }
    // Empty boxes are mostly placeholders shown while a page loads. They turn transparent
    // later, and ours would stay black on top of the text.
    if (!el.firstElementChild && !el.textContent.trim()) {
      return;
    }
    var bg = parse(getComputedStyle(el).backgroundColor);
    // Only solid colours: translucent ones (YouTube's chips, hover tints) are meant to
    // stand out from the page, and blended over a black page they would vanish.
    if (!bg || bg[3] !== 1) {
      return;
    }
    var isBlack = bg[0] === 0 && bg[1] === 0 && bg[2] === 0;
    if (!isBlack && bg[0] <= MAX_CHANNEL && bg[1] <= MAX_CHANNEL && bg[2] <= MAX_CHANNEL) {
      el.style.setProperty('background-color', '#000', 'important');
    }
  }

  function work() {
    scheduled = false;
    var start = Date.now();
    while (queue.length && Date.now() - start < 12) {
      fix(queue.shift());
    }
    if (queue.length) {
      schedule();
    }
  }

  function schedule() {
    if (!scheduled) {
      scheduled = true;
      setTimeout(work, 16);
    }
  }

  function addTree(root) {
    if (!root || root.nodeType !== 1) {
      return;
    }
    queue.push(root);
    var all = root.getElementsByTagName('*');
    for (var i = 0; i < all.length; i++) {
      queue.push(all[i]);
    }
    schedule();
  }

  addTree(document.documentElement);
  new MutationObserver(function (mutations) {
    for (var i = 0; i < mutations.length; i++) {
      var added = mutations[i].addedNodes;
      for (var j = 0; j < added.length; j++) {
        addTree(added[j]);
      }
    }
  }).observe(document.documentElement, {childList: true, subtree: true});
})();
