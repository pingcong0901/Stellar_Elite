(function(){
  if (window.__tpConsentLoaded || document.getElementById('cookieBar')) return;
  window.__tpConsentLoaded = true;
  var choice = null;
  try { choice = localStorage.getItem('tp-consent'); } catch(e) {}
  if (choice) return;
  var lang = (document.documentElement.lang || 'zh').slice(0,2);
  if (lang !== 'en' && lang !== 'ms') lang = 'zh';
  var T = {
    zh: { text: "本网站只使用必要的 Cookie（安全防护、记住你的选择），不使用统计或广告 Cookie。", more: "了解详情", all: "知道了" },
    en: { text: "This website uses only necessary cookies (security and remembering your choice). We do not use analytics or advertising cookies.", more: "Learn more", all: "Got it" },
    ms: { text: "Laman web ini hanya menggunakan kuki yang perlu (keselamatan dan mengingati pilihan anda). Kami tidak menggunakan kuki analitik atau pengiklanan.", more: "Ketahui lagi", all: "Faham" }
  };
  var t = T[lang];
  var box = document.createElement('div');
  box.id = 'tp-cookie';
  box.setAttribute('role','dialog');
  box.style.cssText = 'position:fixed;left:16px;right:16px;bottom:16px;z-index:9999;max-width:980px;margin:0 auto;background:#081A4C;border:1px solid #22408F;border-radius:16px;padding:16px 18px;box-shadow:0 20px 50px rgba(0,0,0,.55);display:flex;flex-wrap:wrap;gap:12px;align-items:center;font-family:-apple-system,BlinkMacSystemFont,"PingFang SC","Microsoft YaHei",sans-serif;color:#F5F7FB';
  box.innerHTML = '<p style="margin:0;flex:1;min-width:240px;font-size:12.5px;line-height:1.6;color:#A9BBE3">' + t.text +
    ' <a href="/policies/cookies.html" style="color:#5DB8F5;text-decoration:underline">' + t.more + '</a></p>' +
    '<button type="button" data-c="all" style="border-radius:10px;padding:9px 14px;font-size:12.5px;cursor:pointer;border:1px solid transparent;background:linear-gradient(180deg,#1D86F0,#0068D5);color:#fff">' + t.all + '</button>';
  function done(v){
    try { localStorage.setItem('tp-consent', v); } catch(e) {}
    if (box.parentNode) box.parentNode.removeChild(box);
  }
  box.addEventListener('click', function(e){
    var b = e.target.closest('button[data-c]');
    if (!b) return;
    done(b.getAttribute('data-c'));
  });
  document.body.appendChild(box);
  setTimeout(function(){ box.style.transition = 'opacity .3s'; }, 50);
})();
