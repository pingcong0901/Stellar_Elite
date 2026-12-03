/*
 * 下载站公共脚本：多语言切换、读取 /version.json 填写版本信息与下载链接、微信内置浏览器提示。
 * 每个页面在引入本脚本前定义 window.SE_PAGE = { i18n: { zh: {...}, en: {...} }, downloads: [{ key, btn, meta }] }。
 */
(function () {
  var page = window.SE_PAGE || { i18n: {}, downloads: [] };
  var COMMON = {
    zh: { ver: '版本', updated: '更新于', beta: '测试版', wx: '请点击右上角 ··· 选择「在浏览器中打开」后再下载', notReady: '即将提供' },
    en: { ver: 'Version', updated: 'Updated', beta: 'Beta', wx: 'Tap ··· in the top-right corner and choose “Open in browser” to download', notReady: 'Coming soon' },
    ms: { ver: 'Versi', updated: 'Dikemas kini', beta: 'Beta', wx: 'Ketik ··· di penjuru kanan atas dan pilih “Buka dalam pelayar” untuk memuat turun', notReady: 'Akan datang' }
  };
  var langs = Object.keys(page.i18n);
  var nav = (navigator.language || '').toLowerCase();
  var lang = nav.indexOf('zh') === 0 ? 'zh' : (nav.indexOf('ms') === 0 && langs.indexOf('ms') >= 0 ? 'ms' : 'en');
  try { var saved = localStorage.getItem('se-lang'); if (saved && langs.indexOf(saved) >= 0) lang = saved; } catch (e) {}
  if (langs.indexOf(lang) < 0) lang = langs[0];
  var info = null;

  function t(key) { return (page.i18n[lang] || {})[key] || (COMMON[lang] || COMMON.en)[key] || ''; }

  function render() {
    document.documentElement.lang = { zh: 'zh-CN', en: 'en', ms: 'ms' }[lang];
    document.title = t('title');
    document.querySelectorAll('[data-i18n]').forEach(function (el) { el.innerHTML = t(el.getAttribute('data-i18n')); });
    document.querySelectorAll('.lang button').forEach(function (b) { b.classList.toggle('on', b.getAttribute('data-lang') === lang); });
    page.downloads.forEach(function (d) {
      var btn = document.getElementById(d.btn), meta = document.getElementById(d.meta);
      var a = info && info[d.key];
      if (!a) {
        // 版本信息缺失 = 该安装包尚未发布
        if (info) { btn.classList.add('disabled'); meta.textContent = t('notReady'); }
        return;
      }
      btn.classList.remove('disabled');
      btn.href = '/files/' + a.file + '?v=' + encodeURIComponent(a.version);
      meta.textContent = t('ver') + ' ' + a.version + (a.beta ? ' · ' + t('beta') : '') + ' · ' + a.size + ' · ' + t('updated') + ' ' + a.updated;
    });
  }

  var langBox = document.querySelector('.lang');
  var LABEL = { zh: '中文', en: 'EN', ms: 'BM' };
  langs.forEach(function (l) {
    var b = document.createElement('button');
    b.textContent = LABEL[l]; b.setAttribute('data-lang', l);
    b.addEventListener('click', function () {
      lang = l;
      try { localStorage.setItem('se-lang', l); } catch (e) {}
      render();
    });
    langBox.appendChild(b);
  });

  if (/MicroMessenger|QQ\//i.test(navigator.userAgent)) {
    var wx = document.createElement('div');
    wx.className = 'wx show';
    wx.innerHTML = '<svg viewBox="0 0 60 60" fill="none" stroke="#C9A96E" stroke-width="3"><path d="M10 50 C 20 20, 35 12, 50 10"/><path d="M40 6 L51 10 L45 20"/></svg><div data-i18n="wx"></div>';
    document.body.appendChild(wx);
  }
  var y = document.getElementById('year'); if (y) y.textContent = new Date().getFullYear();

  fetch('/version.json', { cache: 'no-store' })
    .then(function (r) { return r.ok ? r.json() : {}; })
    .then(function (j) { info = j || {}; render(); })
    .catch(function () { info = {}; render(); });
  render();
})();
