/*
 * 邮件落地页公共脚本（/reset-password、/email-confirm）。不依赖任何外部 CDN，直接调用 Supabase Auth REST 接口。
 * 只用公开的 anon（publishable）key；真正的权限由 Supabase 校验邮件里的一次性令牌保证。
 * 每个页面在引入本脚本前定义 window.SE_AUTH_PAGE = { kind: 'reset' | 'confirm', i18n: { zh, en, ms } }。
 */
(function () {
  var SUPABASE_URL = 'https://fpgdqkxkqixiuszmsovg.supabase.co';
  var ANON_KEY = 'sb_publishable_PwVSyXTx2oDN-wdHvIClgA_1UwK9yxP';
  var page = window.SE_AUTH_PAGE;
  var langs = ['zh', 'en', 'ms'];
  var nav = (navigator.language || '').toLowerCase();
  var lang = nav.indexOf('zh') === 0 ? 'zh' : nav.indexOf('ms') === 0 ? 'ms' : 'en';
  try { var saved = localStorage.getItem('se-lang'); if (saved && langs.indexOf(saved) >= 0) lang = saved; } catch (e) {}
  function t(k) { return (page.i18n[lang] || page.i18n.en)[k] || ''; }

  // 解析链接参数：隐式流程在 # 后面带 access_token / error；token_hash 方式在 ? 后面
  var hash = new URLSearchParams(location.hash.replace(/^#/, ''));
  var query = new URLSearchParams(location.search);
  function param(k) { return hash.get(k) || query.get(k); }
  // 令牌只在内存里使用，立即从地址栏抹掉，避免被截图、书签或历史记录带走
  if (location.hash || location.search) history.replaceState(null, '', location.pathname);

  var state = 'loading', errorKey = null, accessToken = null;
  var box = document.getElementById('content');

  function api(path, method, body, token) {
    return fetch(SUPABASE_URL + '/auth/v1/' + path, {
      method: method,
      headers: { 'apikey': ANON_KEY, 'Authorization': 'Bearer ' + (token || ANON_KEY), 'Content-Type': 'application/json' },
      body: body ? JSON.stringify(body) : undefined
    }).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (j) {
        if (!r.ok) { var e = new Error(j.msg || j.error_description || j.message || ('HTTP ' + r.status)); e.code = j.error_code || j.code; throw e; }
        return j;
      });
    });
  }

  var ICON_OK = '<svg class="state-icon" viewBox="0 0 56 56" fill="none"><circle cx="28" cy="28" r="26" stroke="#7EE2A8" stroke-width="3"/><path d="M17 29l7 7 15-16" stroke="#7EE2A8" stroke-width="3.5" stroke-linecap="round" stroke-linejoin="round"/></svg>';
  var ICON_ERR = '<svg class="state-icon" viewBox="0 0 56 56" fill="none"><circle cx="28" cy="28" r="26" stroke="#FF8A80" stroke-width="3"/><path d="M28 16v16M28 39v1" stroke="#FF8A80" stroke-width="3.5" stroke-linecap="round"/></svg>';

  function render() {
    document.documentElement.lang = { zh: 'zh-CN', en: 'en', ms: 'ms' }[lang];
    document.title = t('title');
    document.querySelectorAll('.lang button').forEach(function (b) { b.classList.toggle('on', b.getAttribute('data-lang') === lang); });
    if (state === 'loading') box.innerHTML = '<p class="sub">' + t('checking') + '</p>';
    else if (state === 'error') box.innerHTML = ICON_ERR + '<h2>' + t('errTitle') + '</h2><p class="sub">' + t(errorKey || 'errInvalid') + '</p>';
    else if (state === 'done') box.innerHTML = ICON_OK + '<h2>' + t('doneTitle') + '</h2><p class="sub">' + t('doneSub') + '</p>';
    else if (state === 'form') {
      var p1 = document.getElementById('pw1'), p2 = document.getElementById('pw2');
      var v1 = p1 ? p1.value : '', v2 = p2 ? p2.value : '';
      box.innerHTML = '<h2>' + t('formTitle') + '</h2><p class="sub">' + t('formSub') + '</p>' +
        '<form id="f" autocomplete="on"><label class="field">' + t('pw1') + '<input id="pw1" type="password" autocomplete="new-password" minlength="6" required></label>' +
        '<label class="field">' + t('pw2') + '<input id="pw2" type="password" autocomplete="new-password" minlength="6" required></label>' +
        '<div class="msg err" id="m"></div><button class="btn primary" id="go" type="submit">' + t('submit') + '</button></form>';
      document.getElementById('pw1').value = v1; document.getElementById('pw2').value = v2;
      document.getElementById('f').addEventListener('submit', submit);
    }
  }

  function submit(ev) {
    ev.preventDefault();
    var a = document.getElementById('pw1').value, b = document.getElementById('pw2').value, m = document.getElementById('m');
    if (a.length < 6) { m.textContent = t('tooShort'); return; }
    if (a !== b) { m.textContent = t('mismatch'); return; }
    var go = document.getElementById('go'); go.classList.add('disabled'); m.textContent = '';
    api('user', 'PUT', { password: a }, accessToken)
      .then(function () {
        // 只用于本次改密的会话，改完立即作废（App 里用新密码重新登录）
        return api('logout?scope=local', 'POST', null, accessToken).catch(function () {});
      })
      .then(function () { accessToken = null; state = 'done'; render(); })
      .catch(function (e) {
        go.classList.remove('disabled');
        if (e.code === 'same_password') m.textContent = t('samePassword');
        else if (e.code === 'weak_password') m.textContent = t('tooShort');
        else if (/expired|invalid|jwt/i.test(e.message)) { state = 'error'; errorKey = 'errExpired'; render(); }
        else m.textContent = t('failed') + ' (' + e.message + ')';
      });
  }

  function start() {
    var err = param('error_code') || param('error');
    if (err) { state = 'error'; errorKey = /expired/.test(err + (param('error_description') || '')) ? 'errExpired' : 'errInvalid'; return render(); }
    var type = param('type');
    if (page.kind === 'confirm') {
      var th = param('token_hash');
      if (th) {
        return api('verify', 'POST', { type: type || 'signup', token_hash: th })
          .then(function (s) { if (s.access_token) api('logout?scope=local', 'POST', null, s.access_token).catch(function () {}); state = 'done'; render(); })
          .catch(function (e) { state = 'error'; errorKey = /expired/i.test(e.message) ? 'errExpired' : 'errInvalid'; render(); });
      }
      // 隐式流程：Supabase 已在跳转前完成确认；网页不保留登录状态
      var at = param('access_token');
      if (at) api('logout?scope=local', 'POST', null, at).catch(function () {});
      state = at || type ? 'done' : 'error'; return render();
    }
    // 重置密码
    if (param('access_token') && (type === 'recovery' || !type)) { accessToken = param('access_token'); state = 'form'; return render(); }
    if (param('token_hash')) {
      return api('verify', 'POST', { type: 'recovery', token_hash: param('token_hash') })
        .then(function (s) { accessToken = s.access_token; state = accessToken ? 'form' : 'error'; render(); })
        .catch(function (e) { state = 'error'; errorKey = /expired/i.test(e.message) ? 'errExpired' : 'errInvalid'; render(); });
    }
    state = 'error'; errorKey = 'errNoToken'; render();
  }

  var langBox = document.querySelector('.lang');
  var LABEL = { zh: '中文', en: 'EN', ms: 'BM' };
  langs.forEach(function (l) {
    var b = document.createElement('button');
    b.textContent = LABEL[l]; b.setAttribute('data-lang', l); b.type = 'button';
    b.addEventListener('click', function () { lang = l; try { localStorage.setItem('se-lang', l); } catch (e) {} render(); });
    langBox.appendChild(b);
  });
  var y = document.getElementById('year'); if (y) y.textContent = new Date().getFullYear();
  render();
  start();
})();
