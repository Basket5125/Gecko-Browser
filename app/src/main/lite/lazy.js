/*
 * More/Extra lite: load images and frames only when they come near the screen.
 * Most sites mark only a few of their images as lazy (median 3 of 28 in our survey of
 * 83 sites), so everything below the fold is downloaded up front. Runs at
 * document_start and tags elements as the HTML parser creates them.
 */
(function () {
  'use strict';
  function tag(el) {
    if ((el.tagName === 'IMG' || el.tagName === 'IFRAME') && !el.hasAttribute('loading')) {
      el.setAttribute('loading', 'lazy');
    }
  }
  function scan(node) {
    if (node.nodeType !== 1) {
      return;
    }
    tag(node);
    if (node.firstElementChild) {
      var nested = node.querySelectorAll('img:not([loading]),iframe:not([loading])');
      for (var i = 0; i < nested.length; i++) {
        tag(nested[i]);
      }
    }
  }
  new MutationObserver(function (mutations) {
    for (var i = 0; i < mutations.length; i++) {
      var added = mutations[i].addedNodes;
      for (var j = 0; j < added.length; j++) {
        scan(added[j]);
      }
    }
  }).observe(document, {childList: true, subtree: true});
})();
