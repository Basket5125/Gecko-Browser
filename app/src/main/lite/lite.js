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
 * menus, dialogs and tooltips. So is a background whose backdrop we cannot work out
 * (an image, or a colour format we don't parse), and any change that would leave the
 * text with poor contrast (Kahoot: white score on white).
 *
 * Work is done in small slices so long pages do not freeze while loading.
 */
(function () {
  'use strict';
  var RGB = /^rgba?\((\d+(?:\.\d+)?)[,\s]+(\d+(?:\.\d+)?)[,\s]+(\d+(?:\.\d+)?)(?:\s*[,/]\s*([\d.]+%?))?\)$/;
  var SRGB = /^color\(srgb ([\d.]+) ([\d.]+) ([\d.]+)(?: \/ ([\d.]+%?))?\)$/;
  var TRANSPARENT = [0, 0, 0, 0];
  var queue = [];
  var scheduled = false;
  var canvasColor;

  function alpha(a) {
    if (a === undefined) {
      return 1;
    }
    return a.charAt(a.length - 1) === '%' ? parseFloat(a) / 100 : parseFloat(a);
  }

  /** [r, g, b, a], TRANSPARENT, or null for colours we cannot read (oklab(), lab()...). */
  function parse(value) {
    if (value === 'transparent' || value === 'rgba(0, 0, 0, 0)') {
      return TRANSPARENT;
    }
    var m = RGB.exec(value);
    if (m) {
      return [+m[1], +m[2], +m[3], alpha(m[4])];
    }
    m = SRGB.exec(value);
    if (m) {
      return [m[1] * 255, m[2] * 255, m[3] * 255, alpha(m[4])];
    }
    return null;
  }

  /**
   * Opaque colour that a node's own box paints, following translucent layers down.
   * null = unknown: a colour we cannot parse, or an image with no solid colour under it.
   */
  function painted(node, style) {
    var c = parse(style.backgroundColor);
    if (!c) {
      return null;
    }
    if (c[3] === 1) {
      return c;
    }
    if (style.backgroundImage !== 'none' || /^(IMG|VIDEO|CANVAS|IFRAME)$/.test(node.tagName)) {
      return null;
    }
    if (c[3] === 0) {
      return TRANSPARENT;
    }
    var under = behind(node);
    return under && mix(c, under);
  }

  /** Colour of the page canvas when no element paints a background. */
  function canvas() {
    if (canvasColor === undefined) {
      // Gecko paints the canvas white unless <html>/<body> set a background.
      canvasColor = [255, 255, 255, 1];
      var roots = [document.documentElement, document.body];
      for (var i = 0; i < roots.length; i++) {
        if (roots[i]) {
          var c = painted(roots[i], getComputedStyle(roots[i]));
          if (c !== TRANSPARENT) {
            canvasColor = c;
            break;
          }
        }
      }
    }
    return canvasColor;
  }

  /** Opaque colour visible behind an element (nearest painted ancestor), or null. */
  function behind(el) {
    for (var node = el.parentElement; node; node = node.parentElement) {
      var c = painted(node, getComputedStyle(node));
      if (c !== TRANSPARENT) {
        return c;
      }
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

  function luminance(c) {
    var l = [0, 1, 2].map(function (i) {
      var v = c[i] / 255;
      return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    });
    return 0.2126 * l[0] + 0.7152 * l[1] + 0.0722 * l[2];
  }

  function contrast(a, b) {
    var la = luminance(a), lb = luminance(b);
    return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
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
      var under = behind(el);
      if (!under) {
        return; // Unknown backdrop (image, unsupported colour): leave it translucent.
      }
      var solid = mix(bg, under);
      var text = parse(style.color);
      if (text && text[3] > 0 && contrast(solid, text) < 3) {
        return; // The guess would make the text hard to read.
      }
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
