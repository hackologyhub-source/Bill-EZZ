/* Billezz Pro Android bridge: runs only inside the installed app (window.BizNative is added by MainActivity).
   Makes Share, PDF/CSV/Excel/backup downloads work in the app window. Does nothing in a normal browser. */
(function () {
  'use strict';
  const N = window.BizNative;
  if (!N) return;
  window.__bizAndroid = true;
  const say = m => { try { toast(m) } catch (e) {} };
  const b64of = blob => new Promise((res, rej) => {
    const r = new FileReader();
    r.onload = () => res(String(r.result).split(',')[1] || '');
    r.onerror = () => rej(r.error);
    r.readAsDataURL(blob);
  });

  // Share receipt text / files through the Android share sheet (WhatsApp, Gmail, Telegram...)
  const share = async d => {
    d = d || {};
    if (d.files && d.files.length) {
      const f = d.files[0];
      N.shareFile(f.name || 'file', f.type || 'application/octet-stream', await b64of(f), d.title || f.name || '');
      return;
    }
    N.shareText(d.title || '', d.text || d.url || '');
  };
  try {
    Object.defineProperty(navigator, 'share', { value: share, configurable: true });
    Object.defineProperty(navigator, 'canShare', { value: () => true, configurable: true });
  } catch (e) {}

  // Print / save as PDF through the Android print dialog
  window.print = function () { try { N.print(); } catch (e) { say('Printing is not available'); } };

  // Save a file to Documents/Billezz Pro, then offer to open/share it
  const save = async (name, mime, blob) => {
    try { N.saveFile(name, mime || blob.type || 'application/octet-stream', await b64of(blob)); }
    catch (e) { say('Could not save ' + name); }
  };

  // CSV, Excel and report downloads call dl()
  window.dl = function (name, mime, data) {
    save(name, mime, new Blob([data], { type: mime }));
    return true;
  };

  // Every other "download" link (backup .json, products.csv, PDF) is caught here
  document.addEventListener('click', function (ev) {
    const a = ev.target && ev.target.closest ? ev.target.closest('a[download]') : null;
    if (!a || !a.href || a.href.indexOf('blob:') !== 0) return;
    ev.preventDefault();
    ev.stopPropagation();
    const name = a.getAttribute('download') || 'file';
    fetch(a.href).then(r => r.blob()).then(b => save(name, b.type, b)).catch(() => say('Could not save ' + name));
  }, true);
})();
