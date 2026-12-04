/*
 * 下载站公共脚本：多语言切换、四个平台的下载按钮（iOS / Android / Windows / macOS）、
 * 读取 /version.json 填写版本信息与下载链接、各平台安装说明、微信内置浏览器提示。
 *
 * 每个页面在引入本脚本前定义：
 *   window.SE_PAGE = { app: 'passenger' | 'driver' | 'admin', i18n: { zh: {...}, en: {...}, ms?: {...} } }
 * version.json 的键：Android = app，Windows = app_windows，macOS = app_mac；iOS 走 App Store / TestFlight，
 * 在 version.json 中写 "<app>_ios": { "url": "https://...", "version": "..." } 后自动启用。
 */
(function () {
  var page = window.SE_PAGE || { app: 'passenger', i18n: {} };
  var ICON = {
    ios: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M16.37 12.67c-.02-2.3 1.88-3.4 1.96-3.46-1.07-1.56-2.73-1.78-3.32-1.8-1.41-.14-2.76.83-3.47.83-.72 0-1.82-.81-2.99-.79-1.54.02-2.96.9-3.75 2.27-1.6 2.78-.41 6.89 1.15 9.14.76 1.1 1.67 2.34 2.86 2.3 1.15-.05 1.58-.74 2.97-.74 1.38 0 1.77.74 2.98.72 1.23-.02 2.01-1.12 2.76-2.23.87-1.28 1.23-2.52 1.25-2.58-.03-.01-2.39-.92-2.4-3.66zM14.1 5.92c.63-.77 1.06-1.83.94-2.9-.91.04-2.02.61-2.67 1.37-.59.68-1.1 1.77-.96 2.81 1.01.08 2.05-.51 2.69-1.28z"/></svg>',
    android: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M17.6 9.48l1.84-3.18a.4.4 0 00-.69-.4l-1.87 3.23A11.5 11.5 0 0012 8.1c-1.74 0-3.38.38-4.88 1.03L5.25 5.9a.4.4 0 00-.69.4L6.4 9.48A10.8 10.8 0 001 18h22a10.8 10.8 0 00-5.4-8.52zM7 15.25a1.25 1.25 0 110-2.5 1.25 1.25 0 010 2.5zm10 0a1.25 1.25 0 110-2.5 1.25 1.25 0 010 2.5z"/></svg>',
    windows: '<svg viewBox="0 0 24 24" fill="currentColor"><path d="M3 5.1l7.4-1v7.1H3V5.1zm8.3-1.1L21 2.6v8.6h-9.7V4zM3 12.8h7.4v7.1L3 18.9v-6.1zm8.3 0H21v8.6l-9.7-1.4v-7.2z"/></svg>'
  };
  ICON.mac = ICON.ios;
  var PLATFORMS = [
    { id: 'ios', key: page.app + '_ios' },
    { id: 'android', key: page.app },
    { id: 'windows', key: page.app + '_windows' },
    { id: 'mac', key: page.app + '_mac' }
  ];
  var COMMON = {
    zh: {
      ver: '版本', updated: '更新于', beta: '测试版', notReady: '即将提供', qr: '用手机扫码，打开本页下载',
      wx: '请点击右上角 ··· 选择「在浏览器中打开」后再下载',
      ios: 'iPhone / iPad', android: 'Android', windows: 'Windows', mac: 'macOS', iosSoon: 'App Store 审核中，即将上线',
      installTitle: '安装说明',
      android1: '下载 APK 后打开安装；如提示“禁止安装未知来源应用”，在弹出的设置中允许本次安装。',
      android2: '以后有新版本时 App 会提示更新，直接覆盖安装即可，无需卸载。',
      windows1: '下载 .msi 安装包并双击运行；如出现“Windows 已保护你的电脑”，点击「更多信息」→「仍要运行」。',
      mac1: '下载 .dmg，打开后把应用拖入「应用程序」；首次打开如被拦截，请到「系统设置 → 隐私与安全性」点击「仍要打开」。（需搭载 Apple 芯片的 Mac）',
      ios1: 'iPhone / iPad 版通过 App Store（测试期为 TestFlight）安装。'
    },
    en: {
      ver: 'Version', updated: 'Updated', beta: 'Beta', notReady: 'Coming soon', qr: 'Scan with your phone to download',
      wx: 'Tap ··· in the top-right corner and choose “Open in browser” to download',
      ios: 'iPhone / iPad', android: 'Android', windows: 'Windows', mac: 'macOS', iosSoon: 'In App Store review, coming soon',
      installTitle: 'How to install',
      android1: 'Open the downloaded APK to install. If unknown sources are blocked, allow it for this install in the prompt.',
      android2: 'When a new version is out, the app will tell you. Just install it over the current one.',
      windows1: 'Run the downloaded .msi. If “Windows protected your PC” appears, click “More info” → “Run anyway”.',
      mac1: 'Open the .dmg and drag the app into Applications. If macOS blocks it the first time, go to System Settings → Privacy & Security and click “Open Anyway”. (Apple silicon Macs)',
      ios1: 'The iPhone / iPad version is installed from the App Store (TestFlight during testing).'
    },
    ms: {
      ver: 'Versi', updated: 'Dikemas kini', beta: 'Beta', notReady: 'Akan datang', qr: 'Imbas dengan telefon untuk memuat turun',
      wx: 'Ketik ··· di penjuru kanan atas dan pilih “Buka dalam pelayar” untuk memuat turun',
      ios: 'iPhone / iPad', android: 'Android', windows: 'Windows', mac: 'macOS', iosSoon: 'Dalam semakan App Store, akan datang',
      installTitle: 'Cara memasang',
      android1: 'Buka fail APK untuk memasang. Jika sumber tidak diketahui disekat, benarkan untuk pemasangan ini.',
      android2: 'Apabila ada versi baharu, aplikasi akan memberitahu anda. Pasang terus di atas versi semasa.',
      windows1: 'Jalankan fail .msi. Jika “Windows protected your PC” muncul, klik “More info” → “Run anyway”.',
      mac1: 'Buka .dmg dan seret aplikasi ke Applications. Jika disekat, pergi ke System Settings → Privacy & Security dan klik “Open Anyway”. (Mac Apple silicon)',
      ios1: 'Versi iPhone / iPad dipasang dari App Store (TestFlight semasa ujian).'
    }
  };

  var langs = Object.keys(page.i18n);
  var nav = (navigator.language || '').toLowerCase();
  var lang = nav.indexOf('zh') === 0 ? 'zh' : (nav.indexOf('ms') === 0 && langs.indexOf('ms') >= 0 ? 'ms' : 'en');
  try { var saved = localStorage.getItem('se-lang'); if (saved && langs.indexOf(saved) >= 0) lang = saved; } catch (e) {}
  if (langs.indexOf(lang) < 0) lang = langs[0];
  var info = null;

  // 当前设备的平台排在第一位并高亮
  var ua = navigator.userAgent;
  var touchMac = /Macintosh/.test(ua) && navigator.maxTouchPoints > 1; // iPadOS 伪装成 Mac
  var mine = /iPhone|iPad|iPod/.test(ua) || touchMac ? 'ios' : /Android/.test(ua) ? 'android' : /Windows/.test(ua) ? 'windows' : /Macintosh/.test(ua) ? 'mac' : 'android';
  PLATFORMS.sort(function (a, b) { return (b.id === mine) - (a.id === mine); });

  function t(key) { return (page.i18n[lang] || {})[key] || (COMMON[lang] || COMMON.en)[key] || ''; }

  var box = document.getElementById('platforms');
  PLATFORMS.forEach(function (p, i) {
    var a = document.createElement('a');
    a.className = 'btn ' + (i === 0 ? 'primary' : 'ghost');
    a.id = 'dl-' + p.id; a.href = '#';
    a.innerHTML = ICON[p.id] + '<span data-i18n="' + p.id + '"></span>';
    var m = document.createElement('div');
    m.className = 'meta'; m.id = 'dl-' + p.id + '-meta';
    box.appendChild(a); box.appendChild(m);
  });
  var steps = document.getElementById('install');
  if (steps) {
    steps.innerHTML = '<h3 data-i18n="installTitle"></h3><ol>' +
      ['android1', 'android2', 'windows1', 'mac1', 'ios1'].map(function (k) { return '<li data-i18n="' + k + '"></li>'; }).join('') + '</ol>';
  }

  function render() {
    document.documentElement.lang = { zh: 'zh-CN', en: 'en', ms: 'ms' }[lang];
    document.title = t('title');
    document.querySelectorAll('[data-i18n]').forEach(function (el) { el.innerHTML = t(el.getAttribute('data-i18n')); });
    document.querySelectorAll('.lang button').forEach(function (b) { b.classList.toggle('on', b.getAttribute('data-lang') === lang); });
    PLATFORMS.forEach(function (p) {
      var btn = document.getElementById('dl-' + p.id), meta = document.getElementById('dl-' + p.id + '-meta');
      var r = info && info[p.key];
      if (!r) {
        // 版本信息缺失 = 该平台尚未发布
        btn.classList.add('disabled'); btn.removeAttribute('download');
        meta.textContent = info ? (p.id === 'ios' ? t('iosSoon') : t('notReady')) : '';
        return;
      }
      btn.classList.remove('disabled');
      if (r.url) { btn.href = r.url; btn.removeAttribute('download'); }  // App Store / TestFlight 链接
      else { btn.href = '/files/' + r.file + '?v=' + encodeURIComponent(r.version); btn.setAttribute('download', ''); }
      meta.textContent = [t('ver') + ' ' + r.version + (r.beta ? ' · ' + t('beta') : ''), r.size, r.updated && t('updated') + ' ' + r.updated]
        .filter(Boolean).join(' · ');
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

  if (/MicroMessenger|QQ\//i.test(ua)) {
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
