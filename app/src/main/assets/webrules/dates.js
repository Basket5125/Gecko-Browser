/*
 * The engine sees a tap on the small calendar or clock of a date field twice: it asks for the date
 * and takes the question back at once. Here the field is asked to open it, once.
 */
'use strict';

addEventListener('click', function (event) {
  var field = event.target;
  if (!event.isTrusted || event.defaultPrevented || field.localName !== 'input'
      || !/^(date|time|datetime-local)$/.test(field.type) || field.disabled || field.readOnly) {
    return;
  }
  try {
    field.showPicker();
    event.preventDefault(); // the engine then leaves this tap alone
  } catch (e) {
    // Not allowed here (a frame of another site): the engine handles the tap as before.
  }
}, true);
