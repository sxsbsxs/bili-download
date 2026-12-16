/* BiliDL Personal Space — complete page controller */
(function () {
  'use strict';

  var Bridge = window.BiliBridge;
  var root = document.getElementById('content');
  var tip = document.getElementById('pullTip');
  var tipText = tip.querySelector('[data-tip-text]');
  var toastNode = document.getElementById('toast');
  var scrollTopButton = document.getElementById('scrollTop');
  var scrollProgress = document.getElementById('scrollProgressFill');

  var NAMES = { favorite: '收藏', bangumi: '追番', coin: '最近投币', like: '最近点赞', video: '投稿' };
  var ORDER = ['favorite', 'bangumi', 'coin', 'like', 'video'];
  var TABS = [{key:'home',label:'主页'},{key:'publish',label:'投稿'},{key:'favorite',label:'收藏'}];
  var ICON = {
    refresh:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 7v5h-5M4 17v-5h5"/><path d="M5.6 9a7 7 0 0 1 11.8-2L20 12M4 12l2.6 5a7 7 0 0 0 11.8-2"/></svg>',
    back:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="m15 5-7 7 7 7"/></svg>',
    favorite:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M3.5 7.5a2 2 0 0 1 2-2h5l2 2h6a2 2 0 0 1 2 2v8.8a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2z"/><path d="M3.5 10h17"/></svg>',
    bangumi:'<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="5" width="16" height="15" rx="2"/><path d="m9 3-2 2m8-2 2 2M10 10l5 2.5-5 2.5z"/></svg>',
    coin:'<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 7v10m3-7.5c-.6-.9-1.5-1.3-3-1.3-1.6 0-2.5.7-2.5 1.7 0 2.8 5.5 1.2 5.5 4.1 0 1.2-1.1 2-3 2-1.4 0-2.5-.5-3.2-1.4"/></svg>',
    like:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 10v10H4V10zM7 19h10a2 2 0 0 0 1.9-1.4l1.6-5.3A2 2 0 0 0 18.6 10H14l.7-3.5a2 2 0 0 0-1.9-2.4L7 10z"/></svg>',
    video:'<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3" y="5" width="18" height="14" rx="2"/><path d="m10 9 5 3-5 3z"/></svg>',
    image:'<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="3.5" y="4.5" width="17" height="15" rx="2"/><circle cx="9" cy="10" r="1.5"/><path d="m5 17 5-4 3 2 3-4 3 6"/></svg>',
    empty:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M7 3.8h7l4 4v12.4H7a2 2 0 0 1-2-2V5.8a2 2 0 0 1 2-2Z"/><path d="M14 3.8v4h4M8.5 12h7M8.5 15.5h5"/></svg>'
  };

  var state = {
    mid:0, account:null, sections:[], tab:'home', homeY:0, signatureExpanded:false,
    loading:true, failed:false, error:'', detail:null,
    detailState:'idle', detailError:'', cache:{},
    homeToken:0, routeToken:0, refreshing:false
  };
  var refs = [];
  var toastTimer = 0;
  var pull = {active:false,vertical:false,startX:0,startY:0,distance:0};
  var PULL_LIMIT = 58;
  var PULL_MAX = 86;

  function esc(value) {
    return String(value === null || value === undefined ? '' : value)
      .replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;')
      .replace(/"/g,'&quot;').replace(/'/g,'&#39;');
  }
  function closest(node, selector) {
    while (node && node.nodeType === 1) {
      if (node.matches && node.matches(selector)) return node;
      node = node.parentNode;
    }
    return null;
  }
  function imgUrl(value) {
    var url = String(value || '').trim();
    if (!url) return '';
    if (url.indexOf('//') === 0) return 'https:' + url;
    if (url.indexOf('http://') === 0) return 'https://' + url.slice(7);
    return /^https:\/\//i.test(url) ? url : '';
  }
  function firstChar(value) {
    var s = String(value || '').trim();
    return s ? s.charAt(0) : 'B';
  }
  function count(value) {
    var n = Number(value);
    if (!isFinite(n) || n <= 0) return '0';
    if (n >= 1e8) return decimal(n / 1e8) + '亿';
    if (n >= 1e4) return decimal(n / 1e4) + '万';
    return String(Math.round(n));
  }
  function decimal(n) {
    return (n >= 100 ? String(Math.round(n)) : n.toFixed(1)).replace(/\.0$/,'');
  }
  function toast(message) {
    var s = String(message || '').trim();
    if (!s) return;
    toastNode.textContent = s;
    toastNode.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function(){toastNode.classList.remove('show');},2400);
  }
  function remember(card) { refs.push(card); return refs.length - 1; }
  function section(key) {
    for (var i=0;i<state.sections.length;i++) if (state.sections[i].key === key) return state.sections[i];
    return null;
  }
  function titleFor(key) {
    var item = section(key);
    return item && item.title ? item.title : (NAMES[key] || '内容');
  }
  function fallback(label, type) {
    if (type === 'avatar') return '<span class="image-fallback avatar-fallback">' + esc(firstChar(label)) + '</span>';
    return '<span class="image-fallback">' + ICON.image + '<small>' + esc(label || '暂无封面') + '</small></span>';
  }
  function image(url, label, type) {
    var src = imgUrl(url);
    if (!src) return fallback(label,type);
    return '<img class="content-image" src="' + esc(src) + '" alt="' + esc(label || '') + '"' +
      (type === 'cover' || type === 'avatar' ? ' fetchpriority="high"' : ' loading="lazy"') +
      ' decoding="async" data-image-type="' + esc(type || 'card') +
      '" data-fallback="' + esc(label || '暂无封面') + '">';
  }
  function badge(value, cls) {
    var text = String(value || '').trim();
    return text ? '<span class="thumb-badge ' + (cls || '') + '">' + esc(text) + '</span>' : '';
  }
  function renderStat(value,label) {
    return '<div class="profile-stat"><strong>' + esc(count(value)) + '</strong><span>' + esc(label) + '</span></div>';
  }

  function renderProfile(account) {
    var name = account.name || 'B站用户';
    var signature = String(account.signature || '这个人还没有填写简介');
    var canExpandSignature = signature.length > 52;
    var signatureClass = state.signatureExpanded ? ' expanded' : '';
    var level = Number(account.level);
    var vip = String(account.vipLabel || (account.vip ? '大会员' : '')).trim();
    var official = String(account.officialTitle || '').trim();
    var tags = '';
    if (isFinite(level) && level > 0) tags += '<span class="level-tag">LV' + esc(Math.min(6,level)) + '</span>';
    if (vip) tags += '<span class="identity-tag vip-tag">' + esc(vip) + '</span>';
    if (official) tags += '<span class="identity-tag official-tag">' + esc(official) + '</span>';

    return '<header class="profile">' +
      '<div class="profile-banner">' + image(account.coverUrl,'暂无头图','cover') +
      '<div class="banner-shade"></div>' +
      '<div class="banner-bar"><span>我的空间</span>' +
      '<button class="icon-button banner-refresh" data-refresh aria-label="刷新">' + ICON.refresh + '</button></div></div>' +
      '<div class="profile-body">' +
      '<div class="profile-topline"><div class="profile-avatar">' +
      image(account.avatarUrl,name,'avatar') + '</div>' +
      '<div class="profile-stats">' + renderStat(account.followerCount,'粉丝') +
      renderStat(account.followingCount,'关注') + renderStat(account.likeCount,'获赞') + '</div></div>' +
      '<div class="profile-name-line"><h1>' + esc(name) + '</h1>' + tags + '</div>' +
      '<div class="profile-uid">UID ' + esc(account.mid || state.mid || '') + '</div>' +
      '<p class="profile-signature' + signatureClass + '">' + esc(signature) + '</p>' +
      (canExpandSignature ? '<button class="signature-toggle" data-signature-toggle>' +
        (state.signatureExpanded ? '收起简介' : '展开简介') + '</button>' : '') +
      '</div></header>';
  }

  function renderTabs() {
    return '<nav class="space-tabs" role="tablist" aria-label="个人空间">' +
      TABS.map(function(item){
        var active = state.tab === item.key;
        return '<button class="space-tab' + (active?' active':'') + '" data-tab="' + item.key +
          '" role="tab" aria-selected="' + (active?'true':'false') + '">' + item.label + '</button>';
      }).join('') + '</nav>';
  }

  function renderShortcuts() {
    var list = ORDER.map(function(key){return section(key);}).filter(function(item){
      return item && ((item.cards || []).length || Number(item.total) > 0);
    });
    if (!list.length) return '';
    return '<nav class="shortcut-strip" aria-label="内容分区">' +
      list.map(function(item){
        var key = item.key;
        return '<button class="shortcut" data-more="' + esc(key) + '">' +
          '<span class="shortcut-icon">' + (ICON[key] || ICON.video) + '</span>' +
          '<span>' + esc(NAMES[key] || item.title) + '</span></button>';
      }).join('') + '</nav>';
  }

  function renderVideoRow(card) {
    var index = remember(card);
    var name = card.title || '未命名视频';
    return '<article class="video-row" data-ref="' + index + '" role="button" tabindex="0" aria-label="打开 ' + esc(name) + '">' +
      '<div class="video-poster">' + image(card.coverUrl,name,'card') + badge(card.badge,'duration-badge') + '</div>' +
      '<div class="video-details"><h3>' + esc(name) + '</h3>' +
      (card.subtitle ? '<p>' + esc(card.subtitle) + '</p>' : '') + '</div>' +
      '<span class="item-arrow"><svg viewBox="0 0 16 16" aria-hidden="true"><path d="m6 3 5 5-5 5"/></svg></span>' +
      '</article>';
  }

  function renderFolder(card) {
    var index = remember(card);
    var name = card.title || '收藏夹';
    var isPrivate = String(card.badge || '') === '私密';
    return '<article class="folder-item" data-ref="' + index + '" role="button" tabindex="0" aria-label="打开 ' + esc(name) + '">' +
      '<div class="folder-art">' + image(card.coverUrl,name,'card') +
      (isPrivate ? badge('私密','private-badge') : '') +
      '<span class="folder-items">' + esc(card.subtitle || '') + '</span></div>' +
      '<h3>' + esc(name) + '</h3></article>';
  }

  function renderAnime(card) {
    var index = remember(card);
    var name = card.title || '番剧';
    return '<article class="anime-item" data-ref="' + index + '" role="button" tabindex="0" aria-label="打开 ' + esc(name) + '">' +
      '<div class="anime-art">' + image(card.coverUrl,name,'card') + badge(card.badge,'anime-badge') + '</div>' +
      '<h3>' + esc(name) + '</h3></article>';
  }

  function renderGrid(cards,key) {
    var isAnime = key === 'bangumi';
    return '<div class="' + (isAnime?'anime-grid':'folder-grid') + '">' +
      (cards || []).map(isAnime?renderAnime:renderFolder).join('') + '</div>';
  }
  function renderList(cards) {
    if (!cards || !cards.length) return renderEmpty('这里还没有内容','');
    return '<div class="video-list">' + cards.map(renderVideoRow).join('') + '</div>';
  }
  function renderEmpty(heading,description) {
    return '<div class="empty-state"><span class="empty-symbol">' + ICON.empty + '</span>' +
      '<h2>' + esc(heading || '暂无内容') + '</h2>' +
      (description?'<p>' + esc(description) + '</p>':'') + '</div>';
  }

  function renderSection(item) {
    var key = item.key || '';
    var cards = item.cards || [];
    if (!cards.length) return '';
    var heading = item.title || NAMES[key] || '更多';
    var limit = key === 'favorite' ? 4 : (key === 'bangumi' ? 3 : 2);
    var preview = cards.slice(0,limit);
    var reliable = key === 'favorite' || key === 'bangumi';
    var total = reliable && Number(item.total) > 0
      ? '<span class="section-total">' + esc(count(item.total)) + '</span>' : '';
    var more = cards.length > limit || (reliable && Number(item.total) > cards.length);
    var body = (key === 'favorite' || key === 'bangumi')
      ? renderGrid(preview,key)
      : '<div class="video-list compact-list">' + preview.map(renderVideoRow).join('') + '</div>';
    return '<section class="content-section section-' + esc(key) + '">' +
      '<div class="section-heading"><div class="section-heading-name"><h2>' + esc(heading) + '</h2>' + total + '</div>' +
      (more?'<button class="section-more" data-more="' + esc(key) + '">查看全部 <svg viewBox="0 0 16 16" aria-hidden="true"><path d="m6 3 5 5-5 5"/></svg></button>':'') +
      '</div>' + body + '</section>';
  }

  function renderHomePanel() {
    var sections = state.sections.slice();
    sections.sort(function(a,b){return ORDER.indexOf(a.key)-ORDER.indexOf(b.key);});
    if (!sections.some(function(item){return item.cards && item.cards.length;})) {
      return renderEmpty('暂时没有公开内容','资料已加载，但目前没有可展示的分区内容。');
    }
    return renderShortcuts() + sections.map(renderSection).join('');
  }
  function renderPublishPanel() {
    var item = section('video');
    var cards = item && item.cards ? item.cards : [];
    return cards.length
      ? '<section class="tab-content"><div class="tab-content-heading"><h2>最近投稿</h2><span>最新发布</span></div>' + renderList(cards) + '</section>'
      : renderEmpty('还没有公开投稿','投稿内容会显示在这里。');
  }
  function renderFavoritePanel() {
    var item = section('favorite');
    var cards = item && item.cards ? item.cards : [];
    return cards.length
      ? '<section class="tab-content"><div class="tab-content-heading"><h2>我的收藏夹</h2>' +
        (Number(item.total)>0?'<span>'+esc(count(item.total))+' 个收藏夹</span>':'') +
        '</div>' + renderGrid(cards,'favorite') + '</section>'
      : renderEmpty('还没有公开收藏夹','创建或公开收藏夹后会显示在这里。');
  }

  function skeletonQuick() {
    var s='';
    for(var i=0;i<5;i++) s+='<span><i class="skeleton sk-icon"></i><i class="skeleton sk-label"></i></span>';
    return '<div class="sk-shortcuts">'+s+'</div>';
  }
  function skeletonGrid() {
    return '<div class="sk-grid"><span><i class="skeleton sk-thumb"></i><i class="skeleton sk-line"></i><i class="skeleton sk-line short"></i></span>' +
      '<span><i class="skeleton sk-thumb"></i><i class="skeleton sk-line"></i><i class="skeleton sk-line short"></i></span></div>';
  }
  function skeletonRows(n) {
    var rows='';
    for(var i=0;i<n;i++) rows+='<div class="sk-row"><i class="skeleton sk-row-cover"></i><span><i class="skeleton sk-line"></i><i class="skeleton sk-line short"></i></span></div>';
    return '<div class="sk-rows">'+rows+'</div>';
  }
  function renderHomeSkeleton() {
    return '<div class="sk-profile"><i class="skeleton sk-banner"></i><div class="sk-profile-inner">' +
      '<i class="skeleton sk-avatar"></i><span class="sk-stats"><i class="skeleton"></i><i class="skeleton"></i><i class="skeleton"></i></span>' +
      '<i class="skeleton sk-name"></i><i class="skeleton sk-line medium"></i><i class="skeleton sk-line"></i></div></div>' +
      '<div class="sk-tabs"><i class="skeleton"></i><i class="skeleton"></i><i class="skeleton"></i></div>' +
      skeletonQuick() + '<section class="sk-section"><i class="skeleton sk-heading"></i>' + skeletonGrid() +
      '</section><section class="sk-section"><i class="skeleton sk-heading"></i>' + skeletonRows(2) + '</section>';
  }
  function renderRowsSkeleton(n) {
    return '<div class="sk-rows detail-loading">' + skeletonRows(n).replace('<div class="sk-rows">','').replace('</div>','') + '</div>';
  }
  function renderError(heading,message) {
    return '<div class="error-state"><span class="error-symbol">' + ICON.empty + '</span>' +
      '<h2>' + esc(heading || '加载失败') + '</h2><p>' + esc(message || '请检查网络连接后重试。') + '</p>' +
      '<button class="retry-button" data-retry>重新加载</button></div>';
  }

  function renderHome() {
    if(state.loading) return renderHomeSkeleton();
    if(state.failed) return renderProfile(state.account || {}) + renderError('个人空间加载失败',state.error);
    return renderProfile(state.account || {}) + renderTabs() +
      '<main class="page-content" role="tabpanel">' +
      (state.tab==='publish'?renderPublishPanel():(state.tab==='favorite'?renderFavoritePanel():renderHomePanel())) +
      '</main>';
  }

  function route() {
    var hash=window.location.hash || '';
    var fm=/^#\/folder\/([^/?]+)(?:\?(.+))?$/.exec(hash);
    if(fm) {
      try {
        var fid=decodeURIComponent(fm[1]), folderName='收藏夹';
        var tm=/(?:^|&)title=([^&]*)/.exec(fm[2] || '');
        if(tm) folderName=decodeURIComponent(tm[1].replace(/\+/g,'%20'));
        return /^\d+$/.test(fid) && Number(fid)>0
          ? {name:'folder',key:fid,title:folderName}
          : {name:'home',key:''};
      } catch(err) { return {name:'home',key:''}; }
    }
    var sm=/^#\/section\/([^/?]+)/.exec(hash);
    if(sm) {
      try {
        var key=decodeURIComponent(sm[1]);
        if(Object.prototype.hasOwnProperty.call(NAMES,key)) return {name:'section',key:key};
      } catch(err2) {}
    }
    return {name:'home',key:''};
  }
  function routeKey(r) { return r.name+':'+r.key; }

  function renderDetail(r) {
    var heading=r.name==='folder'?r.title:titleFor(r.key);
    var body='';
    if(state.detailState==='loading') body=skeletonRows(7);
    else if(state.detailState==='error') body=renderError('内容加载失败',state.detailError);
    else {
      var cards=state.detail?state.detail.cards:[];
      body=(r.name==='section' && (r.key==='favorite'||r.key==='bangumi'))
        ?renderGrid(cards,r.key):renderList(cards);
    }
    return '<header class="detail-bar"><button class="back-button" data-back aria-label="返回">' + ICON.back +
      '</button><h1>' + esc(heading) + '</h1><button class="icon-button detail-refresh" data-refresh aria-label="刷新">' +
      ICON.refresh + '</button></header><div class="detail-heading"><strong>' + esc(heading) +
      '</strong><span>' + (r.name==='folder'?'收藏夹内容':'个人空间内容') + '</span></div>' +
      '<main class="detail-content">' + body + '</main>';
  }
  function render() {
    refs=[];
    var r=route();
    root.innerHTML=r.name==='home'?renderHome():renderDetail(r);
  }

  function fetchHome() {
    return Promise.all([Bridge.call('account',{}),Bridge.call('home',{mid:state.mid||0})])
      .then(function(res){
        var account=res[0]||{}, home=res[1]||{};
        return {account:account,sections:Array.isArray(home.sections)?home.sections:[],
          mid:Number(home.mid||account.mid||state.mid)||0};
      });
  }
  function applyHome(data) {
    state.account=data.account||{};
    state.sections=data.sections||[];
    if(data.mid>0) state.mid=data.mid;
    state.cache={};
  }
  function loadHome(showSkeleton) {
    var token=++state.homeToken;
    if(state.refreshing){state.refreshing=false;hideTip();}
    state.failed=false;state.error='';
    if(showSkeleton!==false){state.loading=true;render();}
    return fetchHome().then(function(data){
      if(token!==state.homeToken)return;
      applyHome(data);state.loading=false;state.failed=false;render();
      if(showSkeleton===false)window.scrollTo(0,state.homeY||0);
    }).catch(function(error){
      if(token!==state.homeToken)return;
      state.loading=false;state.failed=true;
      state.error=error&&error.message?error.message:'网络请求失败';
      render();
    });
  }
  function ensureMid() {
    if(state.mid>0)return Promise.resolve();
    return Bridge.call('account',{}).then(function(account){
      state.account=state.account||account||{};
      state.mid=Number(account&&account.mid)||0;
    });
  }
  function loadDetail(r) {
    var key=routeKey(r), token=++state.routeToken;
    if(state.cache[key]){
      state.detail=state.cache[key];state.detailState='ready';state.detailError='';render();return;
    }
    state.detail=null;state.detailError='';state.detailState='loading';render();
    ensureMid().then(function(){
      if(token!==state.routeToken||routeKey(route())!==key)return null;
      return r.name==='folder'?Bridge.call('folder',{fid:Number(r.key)||0}):
        Bridge.call('section',{mid:state.mid||0,key:r.key});
    }).then(function(data){
      if(!data||token!==state.routeToken||routeKey(route())!==key)return;
      state.detail={cards:Array.isArray(data.cards)?data.cards:[]};
      state.cache[key]=state.detail;state.detailState='ready';render();
    }).catch(function(error){
      if(token!==state.routeToken||routeKey(route())!==key)return;
      state.detailError=error&&error.message?error.message:'网络请求失败';
      state.detailState='error';render();
    });
  }
  function saveHomeY() {
    if(route().name==='home')state.homeY=Math.max(0,window.pageYOffset||0);
  }
  function openCard(card) {
    if(!card)return;
    var url=String(card.url||'').trim();
    if(!url){toast('这个内容暂时无法打开');return;}
    var fid=/(?:[?&])fid=(\d+)/.exec(url);
    if(fid){
      saveHomeY();
      window.location.hash='#/folder/'+fid[1]+'?title='+encodeURIComponent(card.title||'收藏夹');
      return;
    }
    var ss=/\/ss(\d+)/.exec(url), ep=/\/ep(\d+)/.exec(url);
    if(card.poster===true||ss||ep){
      Bridge.call('bangumi',{seasonId:ss?Number(ss[1]):0,epId:ep?Number(ep[1]):0})
        .catch(function(e){toast(e&&e.message?e.message:'打开番剧失败');});
      return;
    }
    if(!/^https:\/\/(?:www\.)?bilibili\.com\//i.test(url)){toast('内容链接格式不正确');return;}
    Bridge.call('open',{url:url}).catch(function(e){toast(e&&e.message?e.message:'打开失败');});
  }
  function goHome() {
    if(route().name!=='home')window.location.replace('#/home');
  }
  function handleBack() {
    if(route().name==='home')return false;
    goHome();return true;
  }
  function selectTab(key) {
    if(!TABS.some(function(t){return t.key===key;})||state.tab===key)return;
    state.tab=key;state.homeY=0;render();window.scrollTo(0,0);
  }
  function retry() {
    var r=route();
    if(r.name==='home')loadHome(true);
    else{delete state.cache[routeKey(r)];loadDetail(r);}
  }
  function refresh() {
    var r=route();
    if(r.name==='home')loadHome(false);
    else{delete state.cache[routeKey(r)];loadDetail(r);}
  }
  function onClick(event) {
    var target=closest(event.target,'[data-tab],[data-more],[data-ref],[data-retry],[data-back],[data-refresh],[data-signature-toggle]');
    if(!target)return;
    if(target.hasAttribute('data-tab')){selectTab(target.getAttribute('data-tab'));return;}
    if(target.hasAttribute('data-signature-toggle')){
      var y=window.pageYOffset||0;
      state.signatureExpanded=!state.signatureExpanded;
      render();window.scrollTo(0,y);return;
    }
    if(target.hasAttribute('data-more')){
      saveHomeY();window.location.hash='#/section/'+encodeURIComponent(target.getAttribute('data-more'));return;
    }
    if(target.hasAttribute('data-ref')){openCard(refs[Number(target.getAttribute('data-ref'))]);return;}
    if(target.hasAttribute('data-retry')){retry();return;}
    if(target.hasAttribute('data-back')){goHome();return;}
    if(target.hasAttribute('data-refresh'))refresh();
  }
  function onKey(event) {
    if(event.key!=='Enter'&&event.key!==' ')return;
    var target=closest(event.target,'[data-ref]');
    if(!target)return;
    event.preventDefault();openCard(refs[Number(target.getAttribute('data-ref'))]);
  }
  function onScroll() {
    var y=window.pageYOffset||document.documentElement.scrollTop||0;
    if(scrollTopButton)scrollTopButton.classList.toggle('visible',y>420);
    if(scrollProgress){
      var doc=document.documentElement;
      var max=Math.max(1,doc.scrollHeight-window.innerHeight);
      scrollProgress.style.width=Math.min(100,Math.max(0,y/max*100))+'%';
    }
  }
  function scrollToTop() {
    try{window.scrollTo({top:0,behavior:'smooth'});}
    catch(err){window.scrollTo(0,0);}
  }

  function onRouteChange() {
    var r=route();
    if(r.name==='home'){
      state.detail=null;state.detailState='idle';render();window.scrollTo(0,state.homeY||0);
    }else{loadDetail(r);window.scrollTo(0,0);}
  }

  function hideTip() {
    tip.classList.remove('show','ready');tip.style.transform='';tipText.textContent='下拉刷新';
  }
  function showTip(text,y) {
    tipText.textContent=text;tip.classList.add('show');
    tip.style.transform='translate(-50%, '+y+'px)';
  }
  function updateTip(distance) {
    tip.classList.add('show');tip.classList.toggle('ready',distance>=PULL_LIMIT);
    tipText.textContent=distance>=PULL_LIMIT?'松手刷新':'下拉刷新';
    tip.style.transform='translate(-50%, '+Math.round(distance)+'px)';
  }
  function pullRefresh() {
    if(state.refreshing||route().name!=='home')return;
    state.refreshing=true;
    var token=++state.homeToken;
    showTip('正在刷新…',12);
    fetchHome().then(function(data){
      if(token!==state.homeToken)return;
      applyHome(data);state.refreshing=false;state.loading=false;state.failed=false;
      hideTip();render();window.scrollTo(0,state.homeY||0);
    }).catch(function(error){
      if(token!==state.homeToken)return;
      state.refreshing=false;hideTip();toast(error&&error.message?error.message:'刷新失败');
    });
  }
  function bindPull() {
    document.addEventListener('touchstart',function(e){
      if(e.touches.length!==1||route().name!=='home'||state.loading||state.failed||
        state.refreshing||(window.pageYOffset||0)>0)return;
      pull.active=true;pull.vertical=false;pull.distance=0;
      pull.startX=e.touches[0].clientX;pull.startY=e.touches[0].clientY;
    },{passive:true});
    document.addEventListener('touchmove',function(e){
      if(!pull.active)return;
      var dx=e.touches[0].clientX-pull.startX,dy=e.touches[0].clientY-pull.startY;
      if(!pull.vertical){
        if(Math.abs(dx)<6&&Math.abs(dy)<6)return;
        pull.vertical=Math.abs(dy)>Math.abs(dx)*1.2;
        if(!pull.vertical){pull.active=false;return;}
      }
      if(dy<=0||(window.pageYOffset||0)>0){pull.distance=0;hideTip();return;}
      pull.distance=Math.min(dy*.56,PULL_MAX);
      if(e.cancelable)e.preventDefault();
      updateTip(pull.distance);
    },{passive:false});
    document.addEventListener('touchend',function(){
      if(!pull.active)return;
      pull.active=false;
      if(pull.distance>=PULL_LIMIT)pullRefresh();else hideTip();
      pull.distance=0;
    },{passive:true});
    document.addEventListener('touchcancel',function(){
      pull.active=false;pull.distance=0;hideTip();
    },{passive:true});
  }
  function bindImages() {
    document.addEventListener('load',function(e){
      var img=e.target;
      if(img&&img.tagName==='IMG'&&img.classList)img.classList.add('loaded');
    },true);
    document.addEventListener('error',function(e){
      var img=e.target;
      if(!img||img.tagName!=='IMG'||img.getAttribute('data-fallback-done'))return;
      img.setAttribute('data-fallback-done','1');
      var node=document.createElement('span'),type=img.getAttribute('data-image-type');
      node.className=type==='avatar'?'image-fallback avatar-fallback':'image-fallback';
      if(type==='avatar')node.textContent=img.getAttribute('data-fallback')||'B';
      else node.innerHTML=ICON.image+'<small>'+esc(img.getAttribute('data-fallback')||'暂无封面')+'</small>';
      if(img.parentNode)img.parentNode.replaceChild(node,img);
    },true);
  }
  function boot() {
    if(!Bridge||typeof Bridge.call!=='function'){
      root.innerHTML=renderError('页面初始化失败','原生数据桥不可用。');return;
    }
    Bridge.onError(function(message){if(!state.loading)toast(message);});
    Bridge.onBack(handleBack);
    root.addEventListener('click',onClick);
    root.addEventListener('keydown',onKey);
    window.addEventListener('hashchange',onRouteChange);
    window.addEventListener('scroll',onScroll,{passive:true});
    if(scrollTopButton)scrollTopButton.addEventListener('click',scrollToTop);
    onScroll();
    bindPull();bindImages();
    if(!window.location.hash){
      try{window.history.replaceState(null,'','#/home');}
      catch(err){window.location.hash='#/home';}
    }
    var r=route();
    if(r.name==='home')loadHome(true);
    else{state.loading=false;loadDetail(r);}
  }
  if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',boot);
  else boot();
})();