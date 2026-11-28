/*
 * All lite levels: square corners around playing videos.
 * A video inside a rounded box with overflow:hidden (a very common player style) is
 * clipped through a rounded mask, which software WebRender redraws for every video
 * frame. On a Galaxy S4 that cut a typical site player from 60 to 2-5 page frames
 * per second while the video played; with square corners it stays at ~55.
 */
(function () {
  'use strict';
  function square(el) {
    el.style.setProperty('border-radius', '0', 'important');
  }
  function unclip(video) {
    square(video);
    for (var el = video.parentElement; el && el !== document.body; el = el.parentElement) {
      var style = getComputedStyle(el);
      if (style.borderRadius !== '0px' &&
          (style.overflowX !== 'visible' || style.overflowY !== 'visible' ||
           style.clipPath !== 'none')) {
        square(el);
      }
    }
  }
  // 'play' does not bubble, but it can be caught on the way down.
  document.addEventListener('play', function (e) {
    if (e.target && e.target.tagName === 'VIDEO') {
      unclip(e.target);
    }
  }, true);
})();
