/*
 * More/Extra lite: make semi-transparent things opaque. Translucent layers are
 * composited on the CPU when WebRender runs in software, on every frame.
 * 74% of the sites we surveyed use rgba()/hsla() colours (median 84 per site).
 *
 * - opacity between 0 and 1          -> opacity 1
 * - background with 0 < alpha < 1    -> the colour it actually shows on screen, i.e.
 *   blended with the background behind it, but fully opaque. (Making the colour opaque
 *   as-is turned e.g. YouTube's rgba(255,255,255,.1) chips into solid white boxes with
 *   white text.)
 * Fully transparent things (opacity 0 / alpha 0) are left alone: pages use them to hide
 * menus, dialogs and tooltips.
 *
 * Work is done in small slices so long pages do not freeze while loading.
 */
(function () {
  'use strict';
  var COLOR = /^rgba?\((\d+),\s*(\d+),\s*(\d+)(?:,\s*([\d.]+))?\)$/;
  var queue = [];
  var scheduled = false;
  var canvasColor = null;

  function parse(value) {
    var m = COLOR.exec(value);
    if (!m) {
      return null;
    }
    return [+m[1], +m[2], +m[3], m[4] === undefined ? 1 : parseFloat(m[4])];
  }

  /** Colour of the page canvas when no element paints a background. */
  function canvas() {
    if (!canvasColor) {
      // Gecko paints the canvas white unless <html>/<body> set a background.
      canvasColor = [255, 255, 255, 1];
      var roots = [document.documentElement, document.body];
      for (var i = 0; i < roots.length; i++) {
        var c = roots[i] && parse(getComputedStyle(roots[i]).backgroundColor);
        if (c && c[3] === 1) {
          canvasColor = c;
          break;
        }
      }
    }
    return canvasColor;
  }

  /** Opaque colour visible behind an element (nearest painted ancestor). */
  function behind(el) {
    var node = el.parentElement;
    while (node) {
      var c = parse(getComputedStyle(node).backgroundColor);
      if (c && c[3] === 1) {
        return c;
      }
      if (c && c[3] > 0) {
        // Ancestor is translucent too: blend it over whatever is behind it.
        var under = behind(node);
        return mix(c, under);
      }
      node = node.parentElement;
    }
    return canvas();
  }

  function mix(top, under) {
    var a = top[3];
    return [
      Math.round(top[0] * a + under[0] * (1 - a)),
      Math.round(top[1] * a + under[1] * (1 - a)),
      Math.round(top[2] * a + under[2] * (1 - a)),
      1
    ];
  }

  function fix(el) {
    if (!el || el.nodeType !== 1 || !el.isConnected) {
      return;
    }
    var style = getComputedStyle(el);
    if (!style) {
      return;
    }
    var opacity = parseFloat(style.opacity);
    if (opacity > 0 && opacity < 1) {
      el.style.setProperty('opacity', '1', 'important');
    }
    var bg = parse(style.backgroundColor);
    if (bg && bg[3] > 0 && bg[3] < 1) {
      var solid = mix(bg, behind(el));
      el.style.setProperty('background-color',
          'rgb(' + solid[0] + ', ' + solid[1] + ', ' + solid[2] + ')', 'important');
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
    // Document order: parents are fixed before their children, so a child blends with
    // its parent's final (opaque) colour.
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
