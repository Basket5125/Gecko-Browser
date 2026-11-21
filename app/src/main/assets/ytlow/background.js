/*
 * Redirect every YouTube video thumbnail (hq720, hqdefault, mqdefault, sddefault,
 * maxresdefault, Shorts oardefault/oar2/frame0, and their .webp variants) to the
 * smallest one, default.jpg (120x90, a few KB). The redirect happens before the
 * request is sent, so the large image is never downloaded.
 */
'use strict';

var THUMB = /^https?:\/\/i\d?\.ytimg\.com\/(?:[a-z]{2}\/)?vi(?:_webp)?\/([A-Za-z0-9_-]{11})\/([^/?#]+)/;

browser.webRequest.onBeforeRequest.addListener(function (details) {
  var match = THUMB.exec(details.url);
  if (!match || match[2] === 'default.jpg') {
    return {};
  }
  return {redirectUrl: 'https://i.ytimg.com/vi/' + match[1] + '/default.jpg'};
}, {urls: ['*://*.ytimg.com/*'], types: ['image', 'imageset', 'main_frame', 'sub_frame', 'other']},
['blocking']);
