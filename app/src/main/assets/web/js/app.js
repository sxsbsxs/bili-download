/* 我的（个人空间）页面渲染与路由 */
(function () {
  'use strict';

  var Bridge = window.BiliBridge;
  var root = document.getElementById('content');
  var tip = document.getElementById('pullTip');
  var tipText = tip.querySelector('[data-tip-text]');
  var toastEl = document.getElementById('toast');

  var PULL_THRESHOLD = 56;
  var PULL_MAX = 84;

  var CHEVRON = '<svg viewBox="0 0 12 12" aria-hidden="true"><path d="M4.3 2.2 8 6l-3.7 3.8"' +
    ' fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" stroke-linejoin="round"/></svg>';
  var BACK_ICON = '<svg viewBox="0 0 16 16" aria-hidden="true"><path d="M10 2.8 5 8l5 5.2"' +
    ' fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round"/></svg>';
  var EMPTY_ICON = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6"' +
    ' stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M7 3.8h7l4 4v12.4' +
    'H7a2 2 0 0 1-2-2V5.8a2 2 0 0 1 2-2Z"/><path d="M14 3.8v4h4M8.5 12h7M8.5 15.5h5"/></svg>';

  var SECTION_NAMES = { video: '投稿', favorite: '收藏', bangumi: '追番', coin: '投币', like: '点赞' };
  var TAB_ITEMS = [['home', '主页'], ['publish', '投稿'], ['favorite', '收藏']];
  var SECTION_ORDER = ['favorite', 'bangumi', 'coin', 'like', 'video'];
  var SECTION_ICONS = {
    favorite: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 5.5h16v14H4zM8 5.5V3.8h8v1.7M8 9.5h8M8 13h5"/></svg>',
    bangumi: '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="5" width="16" height="15" rx="2"/><path d="m9 3-2 2m8-2 2 2M10 10l5 2.5-5 2.5z"/></svg>',
    coin: '<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 7v10m3-7.5c-.6-.9-1.5-1.3-3-1.3-1.6 0-2.5.7-2.5 1.7 0 2.8 5.5 1.2 5.5 4.1 0 1.2-1.1 2-3 2-1.4 0-2.5-.5-3.2-1.4"/></svg>',
    like: '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 10v10H4V10zM7 19h10a2 2 0 0 0 1.9-1.4l1.6-5.3A2 2 0 0 0 18.6 10H14l.7-3.5a2 2 0 0 0-1.9-2.4L7 10z"/></svg>',
    video: '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3" y="5" width="18" height="14" rx="2"/><path d="m10 9 5 3-5 3z"/></svg>'
  };

  var state = {
    mid: 0,
    account: null,
    sections: [],
    tab: 'home',
    homeScrollY: 0,
    loading: true,
    failed: false,
    errorMessage: '',
    detailError: '',
    detail: null,
    detailState: 'idle',
    cache: {}
  };

  var refs = [];
  var toastTimer = 0;
  var refreshing = false;
  var homeRequestVersion = 0;
  var detailRequestVersion = 0;
  var activeDetailRequest = {};

  /* ------------------------------------------------------------------ 工具 */

  function esc(value) {
    return String(value === null || value === undefined ? '' : value)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function closestEl(node, selector) {
    while (node && node.nodeType === 1) {
      if (node.matches && node.matches(selector)) {
        return node;
      }
      node = node.parentNode;
    }
    return null;
  }

  function imgUrl(url) {
    var value = String(url || '').trim();
    if (!value) {
      return '';
    }
    if (value.indexOf('//') === 0) {
      return 'https:' + value;
    }
    if (value.indexOf('http://') === 0) {
      return 'https://' + value.slice(7);
    }
    return value;
  }

  function firstChar(text) {
    var value = String(text || '').trim();
    return value ? value.charAt(0) : 'B';
  }

  function shrink(value) {
    var num = Number(value);
    if (!isFinite(num) || num <= 0) {
      return '0';
    }
    if (num >= 1e8) {
      return trimZero(num / 1e8) + '亿';
    }
    if (num >= 1e4) {
      return trimZero(num / 1e4) + '万';
    }
    return String(Math.round(num));
  }

  function trimZero(value) {
    var text = value >= 100 ? String(Math.round(value)) : value.toFixed(1);
    return text.replace(/\.0$/, '');
  }

  function toast(message) {
    var text = String(message || '').trim();
    if (!text) {
      return;
    }
    toastEl.textContent = text;
    toastEl.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () {
      toastEl.classList.remove('show');
    }, 2200);
  }

  function scrollTop() {
    window.scrollTo(0, 0);
  }

  function ref(card) {
    refs.push(card);
    return refs.length - 1;
  }

  /* -------------------------------------------------------------- 图片标记 */

  function imgTag(url, fallback, lazy) {
    var src = imgUrl(url);
    if (!src) {
      return '<span class="img-fb">' + esc(fallback) + '</span>';
    }
    return '<img src="' + esc(src) + '" alt=""' +
      (lazy ? ' loading="lazy"' : ' fetchpriority="high"') +
      ' decoding="async" data-fb="' + esc(fallback) + '">';
  }

  function badgeHtml(badge, position) {
    var text = String(badge || '').trim();
    if (!text) {
      return '';
    }
    var cls = position === 'bl' ? 'bl' : 'br';
    if (text === '私密') {
      cls += ' badge-private';
    }
    return '<span class="badge ' + cls + '">' + esc(text) + '</span>';
  }

  /* ------------------------------------------------------------- 页面骨架 */

  function skeletonCards(count) {
    var items = '';
    for (var i = 0; i < count; i += 1) {
      items += '<div class="sk-card">' +
        '<div class="sk sk-thumb"></div>' +
        '<div class="sk sk-line sk-mt"></div>' +
        '<div class="sk sk-line sk-mt sk-short"></div>' +
        '</div>';
    }
    return '<div class="sk-grid">' + items + '</div>';
  }

  function skeletonSection() {
    return '<section class="section">' +
      '<div class="section-head"><div class="sk sk-head"></div></div>' +
      '<div class="sk-grid">' +
      '<div class="sk-card"><div class="sk sk-thumb"></div>' +
      '<div class="sk sk-line sk-mt"></div><div class="sk sk-line sk-mt sk-short"></div></div>' +
      '<div class="sk-card"><div class="sk sk-thumb"></div>' +
      '<div class="sk sk-line sk-mt"></div><div class="sk sk-line sk-mt sk-short"></div></div>' +
      '</div></section>';
  }

  function skeletonQuickNav() {
    var items = '';
    for (var i = 0; i < 5; i += 1) {
      items += '<div class="sk-quick-item"><div class="sk sk-quick-icon"></div>' +
        '<div class="sk sk-quick-label"></div></div>';
    }
    return '<div class="sk-quick-nav">' + items + '</div>';
  }

  function skeletonMain() {
    return '<div class="sk sk-cover-block"></div>' +
      '<div class="sk-profile">' +
      '<div class="sk sk-avatar"></div>' +
      '<div class="sk-stats"><div class="sk sk-stat"></div><div class="sk sk-stat"></div>' +
      '<div class="sk sk-stat"></div></div>' +
      '</div>' +
      '<div class="sk-body">' +
      '<div class="sk sk-line w-140"></div>' +
      '<div class="sk sk-line sk-mt w-200"></div>' +
      '<div class="sk sk-line sk-mt w-170"></div>' +
      '<div class="sk-tabs"><div class="sk sk-tab"></div><div class="sk sk-tab"></div>' +
      '<div class="sk sk-tab"></div></div>' +
      '</div>' +
      skeletonQuickNav() +
      skeletonSection() +
      skeletonSection() +
      skeletonSection();
  }

  function skeletonList() {
    var row = '<div class="sk-list-row">' +
      '<div class="sk sk-thumb-row"></div>' +
      '<div class="sk-row-lines">' +
      '<div class="sk sk-line"></div>' +
      '<div class="sk sk-line sk-short"></div>' +
      '</div>' +
      '</div>';
    var rows = '';
    for (var i = 0; i < 7; i += 1) {
      rows += row;
    }
    return '<div class="list">' + rows + '</div>';
  }

  function stateView(title, detail) {
    var message = String(detail || '').trim();
    if (message.length > 120) {
      message = message.slice(0, 120) + '…';
    }
    return '<div class="state">' +
      '<div class="state-icon">' + EMPTY_ICON + '</div>' +
      '<div class="state-title">' + esc(title || '加载失败') + '</div>' +
      '<p class="state-copy">' + esc(message || '请检查网络连接后重试。') + '</p>' +
      '<button class="retry" data-retry>重新加载</button>' +
      '</div>';
  }

  /* ---------------------------------------------------------------- 头部 */

  function renderStat(value, label) {
    return '<div class="stat">' +
      '<span class="stat-num">' + esc(shrink(value)) + '</span>' +
      '<span class="stat-label">' + esc(label) + '</span>' +
      '</div>';
  }

  function renderHero(account) {
    var name = account.name || '我的';
    var levelValue = Number(account.level);
    var level = isFinite(levelValue) && levelValue > 0 ? 'LV' + levelValue : '';
    var tags = [];
    var vipLabel = String(account.vipLabel || (account.vip ? '大会员' : '')).trim();
    var officialTitle = String(account.officialTitle || '').trim();

    if (vipLabel) {
      tags.push('<span class="profile-tag vip">' + esc(vipLabel) + '</span>');
    }
    if (officialTitle) {
      tags.push('<span class="profile-tag official">' + esc(officialTitle) + '</span>');
    }

    return '<header class="hero">' +
      '<div class="hero-cover">' +
      '<div class="hero-toolbar"><span class="hero-toolbar-title">个人空间</span>' +
      '<button class="hero-refresh" data-refresh aria-label="刷新个人空间" title="刷新">' +
      '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 7v5h-5M4 17v-5h5"/>' +
      '<path d="M5.6 9a7 7 0 0 1 11.8-2L20 12M4 12l2.6 5a7 7 0 0 0 11.8-2"/></svg>' +
      '</button></div>' + imgTag(account.coverUrl, firstChar(name)) + '</div>' +
      '<div class="profile-row">' +
      '<div class="avatar">' + imgTag(account.avatarUrl, firstChar(name)) + '</div>' +
      '<div class="stats" aria-label="账号数据">' +
      renderStat(account.followerCount, '粉丝') +
      renderStat(account.followingCount, '关注') +
      renderStat(account.likeCount, '获赞') +
      '</div>' +
      '</div>' +
      '<div class="name-row">' +
      '<h1 class="name">' + esc(name) + '</h1>' +
      (level ? '<span class="lv">' + esc(level) + '</span>' : '') +
      tags.join('') +
      '</div>' +
      (account.mid ? '<div class="meta-row"><span class="meta-item">UID ' + esc(account.mid) +
        '</span></div>' : '') +
      (account.signature ? '<p class="signature">' + esc(account.signature) + '</p>' : '') +
      '</header>';
  }

  function renderTabs() {
    return '<div class="tabs" role="tablist" aria-label="个人空间">' + TAB_ITEMS.map(function (item) {
      var active = state.tab === item[0];
      var label = item[1];
      var countSection = item[0] === 'favorite' ? findSection('favorite') : null;
      var count = countSection && Number(countSection.total) > 0
        ? '<span class="tab-count">' + esc(shrink(countSection.total)) + '</span>'
        : '';
      return '<button class="tab' + (active ? ' active' : '') +
        '" data-tab="' + item[0] + '" role="tab" aria-selected="' + (active ? 'true' : 'false') +
        '">' + label + count + '</button>';
    }).join('') + '</div>';
  }

  function renderQuickNav() {
    var available = SECTION_ORDER.map(function (key) {
      return findSection(key);
    }).filter(function (section) {
      return section && (Number(section.total) > 0 || (section.cards || []).length > 0);
    });
    if (!available.length) {
      return '';
    }
    return '<nav class="quick-nav" aria-label="空间内容快捷入口">' +
      available.map(function (section) {
        var key = section.key;
        var count = Number(section.total);
        var accurateCount = (key === 'favorite' || key === 'bangumi') && count > 0;
        return '<button class="quick-item" data-more="' + esc(key) + '">' +
          '<span class="quick-icon">' + (SECTION_ICONS[key] || SECTION_ICONS.video) + '</span>' +
          '<span class="quick-label">' + esc(SECTION_NAMES[key] || section.title) + '</span>' +
          (accurateCount ? '<span class="quick-count">' + esc(shrink(count)) + '</span>' : '') +
          '</button>';
      }).join('') + '</nav>';
  }

  function renderCardGrid(cards, key, extraClass) {
    var layout = key === 'bangumi' ? 'grid-bangumi' : (key === 'favorite' ? 'grid-fav' : 'grid-video');
    return '<div class="section-grid ' + layout + (extraClass ? ' ' + extraClass : '') + '">' +
      (cards || []).map(function (card) { return renderCard(card, key); }).join('') +
      '</div>';
  }

  /* ---------------------------------------------------------------- 卡片 */

  function renderCard(card, sectionKey) {
    var index = ref(card);
    var kind = sectionKey === 'favorite'
      ? 'fav'
      : (sectionKey === 'bangumi' || card.poster === true ? 'bangumi' : 'video');
    var title = card.title || '';

    var html = '<div class="card card-' + kind + '" data-ref="' + index +
      '" role="button" tabindex="0" aria-label="' + esc(title || '打开内容') + '">' +
      '<div class="card-cover">' +
      imgTag(card.coverUrl, firstChar(title), true) +
      badgeHtml(card.badge, kind === 'bangumi' ? 'bl' : 'br') +
      '</div>' +
      '<p class="ctitle">' + esc(title) + '</p>';

    if (card.subtitle && kind !== 'bangumi') {
      html += '<p class="csub">' + esc(card.subtitle) + '</p>';
    }
    return html + '</div>';
  }

  function renderSection(section) {
    var cards = section.cards || [];
    if (!cards.length) {
      return '';
    }
    var key = section.key || '';
    var previewLimit = key === 'favorite' ? 4 : (key === 'bangumi' ? 3 : 3);
    var previewCards = cards.slice(0, previewLimit);
    var total = Number(section.total);
    var hasAccurateTotal = key === 'favorite' || key === 'bangumi';
    var count = hasAccurateTotal && isFinite(total) && total > 0
      ? '<span class="section-count">' + esc(shrink(total)) + '</span>'
      : '';
    var hasMore = cards.length > previewLimit ||
      (hasAccurateTotal && isFinite(total) && total > cards.length);
    var content = (key === 'favorite' || key === 'bangumi')
      ? renderCardGrid(previewCards, key)
      : '<div class="section-preview-list">' + previewCards.map(renderRow).join('') + '</div>';
    return '<section class="section section-' + esc(key) + '">' +
      '<div class="section-head">' +
      '<div class="section-head-main"><h2 class="section-title">' +
      esc(section.title || SECTION_NAMES[key] || '更多') + '</h2>' + count + '</div>' +
      (hasMore ? '<button class="more" data-more="' + esc(key) + '" aria-label="查看更多' +
        esc(section.title || SECTION_NAMES[key] || '内容') + '">查看更多' + CHEVRON + '</button>' : '') +
      '</div>' +
      content +
      '</section>';
  }

  function renderRow(card) {
    var index = ref(card);
    var title = card.title || '';
    return '<div class="row" data-ref="' + index +
      '" role="button" tabindex="0" aria-label="' + esc(title || '打开内容') + '">' +
      '<div class="row-cover">' +
      imgTag(card.coverUrl, firstChar(title), true) +
      badgeHtml(card.badge, 'br') +
      '</div>' +
      '<div class="row-body">' +
      '<p class="row-title">' + esc(title) + '</p>' +
      (card.subtitle ? '<p class="row-meta">' + esc(card.subtitle) + '</p>' : '') +
      '</div>' +
      '</div>';
  }

  function renderList(cards) {
    if (!cards || !cards.length) {
      return '<div class="empty"><div class="empty-icon">' + EMPTY_ICON + '</div>' +
        '<div class="empty-title">这里还没有内容</div></div>';
    }
    return '<div class="list">' + cards.map(renderRow).join('') + '</div>';
  }

  /* ---------------------------------------------------------------- 渲染 */

  function findSection(key) {
    for (var i = 0; i < state.sections.length; i += 1) {
      if (state.sections[i].key === key) {
        return state.sections[i];
      }
    }
    return null;
  }

  function sectionTitle(key) {
    var section = findSection(key);
    if (section && section.title) {
      return section.title;
    }
    return SECTION_NAMES[key] || '更多';
  }

  function renderTabPanel() {
    if (state.tab === 'publish') {
      var video = findSection('video');
      if (!video || !video.cards || !video.cards.length) {
        return '<div class="empty"><div class="empty-icon">' + EMPTY_ICON + '</div>' +
          '<div class="empty-title">还没有投稿</div></div>';
      }
      return '<section class="section tab-content-section">' +
        '<div class="section-head"><div class="section-head-main">' +
        '<h2 class="section-title">最近投稿</h2>' +
        '</div></div>' + renderList(video.cards) + '</section>';
    }
    if (state.tab === 'favorite') {
      var favorite = findSection('favorite');
      if (!favorite || !favorite.cards || !favorite.cards.length) {
        return '<div class="empty"><div class="empty-icon">' + EMPTY_ICON + '</div>' +
          '<div class="empty-title">还没有公开收藏</div></div>';
      }
      return '<section class="section tab-content-section">' +
        '<div class="section-head"><div class="section-head-main">' +
        '<h2 class="section-title">我的收藏夹</h2>' +
        '<span class="section-count">' + esc(shrink(favorite.total || favorite.cards.length)) + '</span>' +
        '</div></div>' + renderCardGrid(favorite.cards, 'favorite') + '</section>';
    }
    var sections = state.sections.filter(function (section) {
      return section.cards && section.cards.length;
    });
    if (!sections.length) {
      return '<div class="empty"><div class="empty-icon">' + EMPTY_ICON + '</div>' +
        '<div class="empty-title">暂无公开内容</div></div>';
    }
    return renderQuickNav() + sections.map(renderSection).join('');
  }

  function renderMainPage() {
    if (state.loading) {
      return skeletonMain();
    }
    if (state.failed) {
      return stateView('个人空间加载失败', state.errorMessage);
    }
    return renderHero(state.account || {}) + renderTabs() +
      '<div class="panel">' + renderTabPanel() + '</div>';
  }

  function renderDetailPage(route) {
    var section = route.name === 'section' ? findSection(route.key) : null;
    var title = section ? sectionTitle(route.key) : '收藏夹';
    var body;
    if (state.detailState === 'loading') {
      body = skeletonList();
    } else if (state.detailState === 'error') {
      body = stateView('列表加载失败', state.detailError);
    } else if (route.name === 'section' && state.detail) {
      var cards = state.detail.cards || [];
      var count = Number(section && section.total);
      var summary = '<div class="detail-summary"><span>' + esc(title) + '</span>' +
        (count > 0 ? '<span class="detail-total">共 ' + esc(shrink(count)) + ' 项</span>' : '') +
        '</div>';
      if (route.key === 'favorite' || route.key === 'bangumi') {
        body = summary + (cards.length
          ? '<section class="section detail-grid-section">' + renderCardGrid(cards, route.key) + '</section>'
          : renderList(cards));
      } else {
        body = summary + renderList(cards);
      }
    } else {
      body = renderList(state.detail ? state.detail.cards : []);
    }
    return '<div class="nav">' +
      '<button class="nav-back" data-back>' + BACK_ICON + '<span>返回</span></button>' +
      '<div class="nav-title">' + esc(title) + '</div>' +
      '<button class="nav-refresh" data-refresh aria-label="刷新列表" title="刷新">' +
      '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 7v5h-5M4 17v-5h5"/>' +
      '<path d="M5.6 9a7 7 0 0 1 11.8-2L20 12M4 12l2.6 5a7 7 0 0 0 11.8-2"/></svg></button>' +
      '</div>' + body;
  }

  function render() {
    refs = [];
    var route = currentRoute();
    root.innerHTML = route.name === 'home' ? renderMainPage() : renderDetailPage(route);
  }

  /* ---------------------------------------------------------------- 路由 */

  function currentRoute() {
    var match = /^#\/(section|folder)\/([^/?]+)/.exec(window.location.hash || '');
    if (!match) {
      return { name: 'home', key: '' };
    }
    var key;
    try {
      key = decodeURIComponent(match[2]);
    } catch (error) {
      return { name: 'home', key: '' };
    }
    if (match[1] === 'section') {
      return Object.prototype.hasOwnProperty.call(SECTION_NAMES, key)
        ? { name: 'section', key: key }
        : { name: 'home', key: '' };
    }
    return /^\d+$/.test(key) && Number(key) > 0
      ? { name: 'folder', key: key }
      : { name: 'home', key: '' };
  }

  function routeKey(route) {
    return route.name + ':' + route.key;
  }

  function goHome() {
    if (currentRoute().name === 'home') {
      return;
    }
    window.location.replace('#/home');
  }

  function handleBack() {
    if (currentRoute().name === 'home') {
      return false;
    }
    goHome();
    return true;
  }

  /* ---------------------------------------------------------------- 数据 */

  function fetchAll() {
    return Promise.all([
      Bridge.call('account', {}),
      Bridge.call('home', { mid: state.mid || 0 })
    ]).then(function (result) {
      var account = result[0] || {};
      var home = result[1] || {};
      return {
        account: account,
        sections: Array.isArray(home.sections) ? home.sections : [],
        mid: Number(home.mid || account.mid || state.mid) || 0
      };
    });
  }

  function applyHomeData(data) {
    state.account = data.account || {};
    state.sections = data.sections || [];
    if (data.mid > 0) {
      state.mid = data.mid;
    }
    state.cache = {};
  }

  function load() {
    if (refreshing) {
      refreshing = false;
      hideTip();
    }
    var requestVersion = ++homeRequestVersion;
    state.loading = true;
    state.failed = false;
    state.errorMessage = '';
    render();
    return fetchAll().then(function (data) {
      if (requestVersion !== homeRequestVersion) {
        return;
      }
      applyHomeData(data);
      state.loading = false;
      state.errorMessage = '';
      render();
    }).catch(function (error) {
      if (requestVersion !== homeRequestVersion) {
        return;
      }
      state.loading = false;
      state.failed = true;
      state.errorMessage = error && error.message ? error.message : '网络请求失败';
      render();
    });
  }

  function ensureMid() {
    if (state.mid) {
      return Promise.resolve();
    }
    return Bridge.call('account', {}).then(function (account) {
      if (!account) {
        return;
      }
      state.account = state.account || account;
      if (account.mid) {
        state.mid = account.mid;
      }
    }).catch(function () {
      /* 忽略：详情页自行处理失败 */
    });
  }

  function loadDetail(route) {
    var key = routeKey(route);
    var requestVersion = ++detailRequestVersion;
    activeDetailRequest[key] = requestVersion;

    if (state.cache[key]) {
      state.detail = state.cache[key];
      state.detailState = 'ready';
      state.detailError = '';
      render();
      return;
    }

    state.detail = null;
    state.detailError = '';
    state.detailState = 'loading';
    render();

    ensureMid().then(function () {
      if (activeDetailRequest[key] !== requestVersion || routeKey(currentRoute()) !== key) {
        return null;
      }
      return route.name === 'section'
        ? Bridge.call('section', { mid: state.mid || 0, key: route.key })
        : Bridge.call('folder', { fid: Number(route.key) || 0 });
    }).then(function (data) {
      if (!data || activeDetailRequest[key] !== requestVersion || routeKey(currentRoute()) !== key) {
        return;
      }
      state.detail = { cards: Array.isArray(data.cards) ? data.cards : [] };
      state.cache[key] = state.detail;
      state.detailState = 'ready';
      state.detailError = '';
      render();
    }).catch(function (error) {
      if (activeDetailRequest[key] !== requestVersion || routeKey(currentRoute()) !== key) {
        return;
      }
      state.detailError = error && error.message ? error.message : '网络请求失败';
      state.detailState = 'error';
      render();
    });
  }

  function retry() {
    var route = currentRoute();
    if (route.name === 'home') {
      load();
      return;
    }
    delete state.cache[routeKey(route)];
    loadDetail(route);
  }

  function openCard(card) {
    if (!card) {
      return;
    }
    var url = String(card.url || '');

    if (!url) {
      toast('这个内容暂时无法打开');
      return;
    }

    var fid = /(?:[?&])fid=(\d+)/.exec(url);
    if (fid) {
      window.location.hash = '#/folder/' + fid[1];
      return;
    }

    var isBangumi = card.poster === true || /\/bangumi\/play\/(?:ep|ss)\d+/i.test(url);
    if (isBangumi) {
      var season = /\/ss(\d+)/.exec(url);
      var episode = /\/ep(\d+)/.exec(url);
      Bridge.call('bangumi', {
        seasonId: season ? Number(season[1]) : 0,
        epId: episode ? Number(episode[1]) : 0
      }).catch(function (error) {
        toast(error && error.message ? error.message : '打开番剧失败');
      });
      return;
    }

    if (!/^https:\/\/(?:www\.)?bilibili\.com\//i.test(url) &&
        !/^https:\/\/space\.bilibili\.com\//i.test(url)) {
      toast('内容链接格式不正确');
      return;
    }
    Bridge.call('open', { url: url }).catch(function (error) {
      toast(error && error.message ? error.message : '打开失败');
    });
  }

  /* ---------------------------------------------------------------- 事件 */

  function selectTab(tab) {
    if (TAB_ITEMS.every(function (item) { return item[0] !== tab; })) {
      return;
    }
    if (state.tab === tab) {
      return;
    }
    state.tab = tab;
    state.homeScrollY = 0;
    render();
    scrollTop();
  }

  function onClick(event) {
    var target = closestEl(event.target, '[data-tab],[data-more],[data-ref],[data-retry],[data-back],[data-refresh]');
    if (!target) {
      return;
    }
    if (target.hasAttribute('data-tab')) {
      selectTab(target.getAttribute('data-tab'));
      return;
    }
    if (target.hasAttribute('data-more')) {
      if (currentRoute().name === 'home') {
        state.homeScrollY = Math.max(0, window.pageYOffset || 0);
      }
      window.location.hash = '#/section/' + encodeURIComponent(target.getAttribute('data-more'));
      return;
    }
    if (target.hasAttribute('data-ref')) {
      openCard(refs[Number(target.getAttribute('data-ref'))]);
      return;
    }
    if (target.hasAttribute('data-retry')) {
      retry();
      return;
    }
    if (target.hasAttribute('data-back')) {
      goHome();
      return;
    }
    if (target.hasAttribute('data-refresh')) {
      if (currentRoute().name === 'home') {
        load();
      } else {
        delete state.cache[routeKey(currentRoute())];
        loadDetail(currentRoute());
      }
    }
  }

  function onRouteChange() {
    var route = currentRoute();
    if (route.name === 'home') {
      state.detail = null;
      state.detailState = 'idle';
      render();
      window.scrollTo(0, state.homeScrollY || 0);
    } else {
      loadDetail(route);
      scrollTop();
    }
  }

  /* ------------------------------------------------------- 下拉刷新（自实现） */

  function showTip(text, offset) {
    tipText.textContent = text;
    tip.classList.add('show');
    tip.style.transform = 'translate(-50%, ' + offset + 'px)';
  }

  function hideTip() {
    tip.classList.remove('show', 'ready');
    tip.style.transform = '';
    tipText.textContent = '下拉刷新';
  }

  function updateTip(distance) {
    if (distance <= 0) {
      hideTip();
      return;
    }
    tip.classList.add('show');
    tip.classList.toggle('ready', distance >= PULL_THRESHOLD);
    tipText.textContent = distance >= PULL_THRESHOLD ? '松手刷新' : '下拉刷新';
    tip.style.transform = 'translate(-50%, ' + Math.round(distance) + 'px)';
  }

  function doRefresh() {
    if (refreshing || currentRoute().name !== 'home') {
      return;
    }
    refreshing = true;
    var requestVersion = ++homeRequestVersion;
    showTip('刷新中…', 12);
    fetchAll().then(function (data) {
      if (requestVersion !== homeRequestVersion) {
        return;
      }
      applyHomeData(data);
      refreshing = false;
      hideTip();
      render();
    }).catch(function (error) {
      if (requestVersion !== homeRequestVersion) {
        return;
      }
      refreshing = false;
      hideTip();
      toast(error && error.message ? error.message : '刷新失败，请稍后重试');
    });
  }

  function bindPull() {
    var startX = 0;
    var startY = 0;
    var distance = 0;
    var tracking = false;
    var vertical = false;

    document.addEventListener('touchstart', function (event) {
      if (event.touches.length !== 1) {
        return;
      }
      if (currentRoute().name !== 'home' || state.loading || state.failed || refreshing) {
        return;
      }
      if (window.pageYOffset > 0) {
        return;
      }
      tracking = true;
      vertical = false;
      distance = 0;
      startX = event.touches[0].clientX;
      startY = event.touches[0].clientY;
    }, { passive: true });

    document.addEventListener('touchmove', function (event) {
      if (!tracking) {
        return;
      }
      var dx = event.touches[0].clientX - startX;
      var dy = event.touches[0].clientY - startY;
      if (!vertical) {
        if (Math.abs(dx) < 6 && Math.abs(dy) < 6) {
          return;
        }
        vertical = Math.abs(dy) > Math.abs(dx) * 1.2;
        if (!vertical) {
          tracking = false;
          return;
        }
      }
      if (dy <= 0 || window.pageYOffset > 0) {
        distance = 0;
        hideTip();
        return;
      }
      distance = Math.min(dy * 0.55, PULL_MAX);
      if (event.cancelable) {
        event.preventDefault();
      }
      updateTip(distance);
    }, { passive: false });

    document.addEventListener('touchend', function () {
      if (!tracking) {
        return;
      }
      tracking = false;
      if (distance >= PULL_THRESHOLD) {
        doRefresh();
      } else {
        hideTip();
      }
      distance = 0;
    }, { passive: true });

    document.addEventListener('touchcancel', function () {
      if (!tracking) {
        return;
      }
      tracking = false;
      distance = 0;
      hideTip();
    }, { passive: true });
  }

  /* ---------------------------------------------------------------- 启动 */

  function boot() {
    Bridge.onError(function (message) {
      if (state.loading) {
        return;
      }
      toast(message);
    });
    Bridge.onBack(handleBack);
    bindPull();
    root.addEventListener('click', onClick);
    root.addEventListener('keydown', function (event) {
      if (event.key !== 'Enter' && event.key !== ' ') {
        return;
      }
      var target = closestEl(event.target, '[data-ref]');
      if (!target) {
        return;
      }
      event.preventDefault();
      openCard(refs[Number(target.getAttribute('data-ref'))]);
    });
    document.addEventListener('error', function (event) {
      var el = event.target;
      if (!el || el.tagName !== 'IMG' || el.getAttribute('data-fb-done')) {
        return;
      }
      el.setAttribute('data-fb-done', '1');
      var fallback = document.createElement('span');
      fallback.className = 'img-fb';
      fallback.textContent = el.getAttribute('data-fb') || 'B';
      if (el.parentNode) {
        el.parentNode.replaceChild(fallback, el);
      }
    }, true);
    window.addEventListener('hashchange', onRouteChange);

    if (!window.location.hash) {
      try {
        window.history.replaceState(null, '', '#/home');
      } catch (err) {
        window.location.hash = '#/home';
      }
    }

    var route = currentRoute();
    if (route.name === 'home') {
      load();
    } else {
      state.loading = false;
      loadDetail(route);
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', boot);
  } else {
    boot();
  }
})();
