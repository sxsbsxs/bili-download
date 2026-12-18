/* BiliDl HTML application — home, search, downloads, account and settings */
(function () {
  'use strict';

  var content = document.getElementById('appContent');
  var header = document.getElementById('appHeader');
  var bottomNav = document.getElementById('bottomNav');
  var toastNode = document.getElementById('toast');
  var modalLayer = document.getElementById('modalLayer');

  var ICON = {
    search:'<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="10.8" cy="10.8" r="6.8"/><path d="m16 16 5 5"/></svg>',
    refresh:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M20 7v5h-5M4 17v-5h5"/><path d="M5.5 9a7 7 0 0 1 12-2L20 12M4 12l2.5 5a7 7 0 0 0 12-2"/></svg>',
    back:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="m15 5-7 7 7 7"/></svg>',
    download:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3v12m-5-5 5 5 5-5"/><path d="M4 17v3h16v-3"/></svg>',
    play:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="m9 6 10 6-10 6z"/></svg>',
    pause:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8 5h3v14H8zM15 5h3v14h-3z"/></svg>',
    info:'<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 11v5m0-8h.01"/></svg>',
    more:'<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="5" cy="12" r="1"/><circle cx="12" cy="12" r="1"/><circle cx="19" cy="12" r="1"/></svg>',
    empty:'<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="5" width="16" height="14" rx="2"/><path d="M8 9h8M8 13h5"/></svg>',
    chevron:'<svg viewBox="0 0 16 16" aria-hidden="true"><path d="m6 3 5 5-5 5"/></svg>',
    close:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="m6 6 12 12M18 6 6 18"/></svg>',
    trash:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 7h16M9 7V4h6v3m3 0-1 13H7L6 7m3 3v7m6-7v7"/></svg>',
    folder:'<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4.1 8.5V6.5h5.5l2 2H20v9.2a1.8 1.8 0 0 1-1.8 1.8H5.9a1.8 1.8 0 0 1-1.8-1.8z"/></svg>',
    history:'<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="12" r="8"/><path d="M12 8v4l2.4 1.2"/></svg>'
  };

  var state = {
    tab:0,
    view:'home',
    channel:'recommend',
    feed:[],
    feedPage:1,
    feedLoading:false,
    feedHasMore:true,
    feedError:'',
    feedToken:0,
    searchToken:0,
    searchQuery:'',
    searchCategory:'video',
    searchOrder:'totalrank',
    searchDuration:0,
    searchResults:[],
    searchPage:1,
    searchLoading:false,
    searchHasMore:true,
    searchError:'',
    downloadFilter:'all',
    tasks:[],
    tasksLoading:false,
    tasksError:'',
    account:null,
    settings:null,
    profileLoading:false,
    profileStatsLoading:false,
    profileStatsReady:false,
    profileStatsError:'',
    openTaskMenuId:null,
    history:[],
    busy:false
  };

  var channelList = [
    {id:'recommend',label:'推荐'},
    {id:'popular',label:'热门'},
    {id:'rid:13',label:'番剧'},
    {id:'rid:181',label:'影视'},
    {id:'rid:1',label:'动画'},
    {id:'rid:4',label:'游戏'},
    {id:'rid:3',label:'音乐'},
    {id:'rid:188',label:'科技'},
    {id:'rid:160',label:'生活'},
    {id:'rid:211',label:'美食'},
    {id:'rid:234',label:'运动'}
  ];
  var qualityNames = ['自动（最高可用）','1080P','720P','480P','360P'];
  var connectionNames = ['1 连接','2 连接','3 连接','5 连接','8 连接','16 连接','32 连接','64 连接','128 连接（默认）','256 连接（最高）'];
  var categoryNames = [
    {id:'video',label:'视频'},
    {id:'all',label:'综合'},
    {id:'media_bangumi',label:'番剧'},
    {id:'media_ft',label:'影视'},
    {id:'bili_user',label:'用户'}
  ];
  var statusNames = {downloading:'下载中',queued:'等待中',paused:'已暂停',failed:'失败',completed:'已完成'};
  var toastTimer = 0;
  var reqSeq = 0;
  var pending = new Map();

  function esc(value) {
    return String(value===null||value===undefined?'':value)
      .replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;')
      .replace(/"/g,'&quot;').replace(/'/g,'&#39;');
  }
  function imageUrl(value) {
    var s=String(value||'').trim();
    if(s.indexOf('//')===0)return 'https:'+s;
    if(s.indexOf('http://')===0)return 'https://'+s.slice(7);
    return /^https:\/\//i.test(s)?s:'';
  }
  function fmtCount(value) {
    var n=Number(value);
    if(!isFinite(n)||n<=0)return '0';
    if(n>=1e8)return (n/1e8).toFixed(1).replace(/\.0$/,'')+'亿';
    if(n>=1e4)return (n/1e4).toFixed(1).replace(/\.0$/,'')+'万';
    return String(Math.round(n));
  }
  function fmtSize(value) {
    var n=Number(value)||0;
    if(n<=0)return '';
    var units=['B','KB','MB','GB','TB'],i=0;
    while(n>=1024&&i<units.length-1){n/=1024;i++;}
    return (i===0?Math.round(n):n.toFixed(1))+' '+units[i];
  }
  function toast(message) {
    toastNode.textContent=String(message||'');
    toastNode.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer=setTimeout(function(){toastNode.classList.remove('show');},2300);
  }
  function request(action,payload) {
    return new Promise(function(resolve,reject){
      var host=window.BiliHost;
      if(!host||typeof host.request!=='function'){reject(new Error('原生桥不可用'));return;}
      var id='h'+(++reqSeq);
      pending.set(id,{resolve:resolve,reject:reject});
      try{host.request(id,action,JSON.stringify(payload||{}));}
      catch(error){pending.delete(id);reject(error);}
    });
  }
  window.BiliHtmlReceive=function(id,json) {
    var job=pending.get(id);if(!job)return;
    pending.delete(id);
    try{job.resolve(json?JSON.parse(json):{});}
    catch(error){job.reject(new Error('响应数据解析失败'));}
  };
  window.BiliHtmlError=function(id,message) {
    var job=pending.get(id);if(!job)return;
    pending.delete(id);job.reject(new Error(String(message||'请求失败')));
  };

  function setSearchExpanded(value) {
    try{if(window.BiliHost&&window.BiliHost.setSearchExpanded)window.BiliHost.setSearchExpanded(!!value);}
    catch(error){}
  }
  function headerSearch() {
    return '<button class="header-search" data-open-search aria-label="打开搜索">' + ICON.search + '</button>';
  }
  function homeHeader() {
    return '<div class="header-main">' +
      '<div class="header-brand" aria-label="BiliDl 首页"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="M8 4 6 2M16 4l2-2"/><rect x="3" y="5" width="18" height="15" rx="4"/><path d="M8.5 10v5M15.5 10v5"/></svg><span>BiliDl</span></div>' +
      headerSearch() +
      '<button class="header-action" data-refresh aria-label="刷新首页">' + ICON.refresh + '</button></div>';
  }
  function headerTitle(title,subtitle,actions) {
    return '<div class="header-title"><h1>'+esc(title)+'</h1>' +
      '<div class="header-tools">'+(actions||'')+'</div></div>';
  }
  function updateNav() {
    Array.prototype.forEach.call(bottomNav.querySelectorAll('[data-tab]'),function(item){
      var active=Number(item.getAttribute('data-tab'))===state.tab;
      item.classList.toggle('active',active);
      if(active)item.setAttribute('aria-current','page');
      else item.removeAttribute('aria-current');
    });
  }
  function switchTab(index) {
    state.tab=Math.max(0,Math.min(2,Number(index)||0));
    state.openTaskMenuId=null;
    state.view=state.tab===0?'home':(state.tab===1?'downloads':'profile');
    setSearchExpanded(false);
    request('tab_selected',{index:state.tab}).catch(function(){});
    render();
    if(state.tab===0)loadFeed(true);
    if(state.tab===1)loadDownloads();
    if(state.tab===2)loadProfile();
  }
  function render() {
    updateNav();
    if(state.view==='search'){renderSearch();return;}
    if(state.tab===0){renderHome();return;}
    if(state.tab===1){renderDownloads();return;}
    renderProfile();
  }
  function loadingRows() {
    var out='<div class="video-feed skeleton-feed" aria-label="正在加载视频">';
    for(var i=0;i<5;i++)out+='<div class="video-row skeleton-row"><div class="skeleton skeleton-cover"></div><div class="skeleton-copy"><div class="skeleton skeleton-line"></div><div class="skeleton skeleton-line"></div><div class="skeleton skeleton-line short"></div></div></div>';
    return out+'</div>';
  }
  function empty(title,description,buttonText,action) {
    return '<div class="empty-state">'+ICON.empty+'<strong>'+esc(title)+'</strong><p>'+esc(description||'')+'</p>'+
      (buttonText?'<button class="primary-button" data-action="'+esc(action||'')+'">'+esc(buttonText)+'</button>':'')+'</div>';
  }
  function errorPanel(title,message,retryAction) {
    return '<div class="error-panel"><strong>'+esc(title)+'</strong><p>'+esc(message)+'</p>'+
      '<button class="primary-button" data-action="'+esc(retryAction||'refresh')+'">重新加载</button></div>';
  }
  function videoRow(video,index) {
    var cover=imageUrl(video.cover);
    var image=cover
      ? '<img src="'+esc(cover)+'" alt="" loading="lazy" decoding="async" data-image-type="video">'
      : '<span class="video-cover-placeholder">封面加载中</span>';
    var author=String(video.author||'B站用户').trim();
    var play=String(video.play||'').trim();
    return '<article class="video-row" data-video="'+index+'" role="button" tabindex="0" aria-label="打开视频：'+esc(video.title||'未命名视频')+'">' +
      '<div class="video-cover">'+image+(video.duration?'<span class="video-duration">'+esc(video.duration)+'</span>':'')+'</div>' +
      '<div class="video-row-copy"><h3 class="video-title">'+esc(video.title||'未命名视频')+'</h3>' +
      '<div class="video-meta"><span class="author">'+esc(author)+'</span>'+
      (play?'<span class="meta-divider"></span><span class="play">播放 '+esc(play)+'</span>':'')+
      '</div></div></article>';
  }
  function homeVideoCard(video,index) {
    var cover=imageUrl(video.cover);
    var image=cover
      ? '<img src="'+esc(cover)+'" alt="" loading="lazy" decoding="async" data-image-type="video">'
      : '<span class="video-cover-placeholder">封面暂不可用</span>';
    var author=String(video.author||'B站用户').trim();
    var play=String(video.play||'').trim();
    var viewIcon='<svg viewBox="0 0 20 20" aria-hidden="true"><path d="M2 10s2.8-5 8-5 8 5 8 5-2.8 5-8 5-8-5-8-5Z"/><circle cx="10" cy="10" r="2.2"/></svg>';
    var authorIcon='<svg viewBox="0 0 20 20" aria-hidden="true"><circle cx="10" cy="6.5" r="3"/><path d="M3.5 17a6.5 6.5 0 0 1 13 0"/></svg>';
    return '<article class="video-grid-card" data-video="'+index+'" role="button" tabindex="0" aria-label="打开视频：'+esc(video.title||'未命名视频')+'">' +
      '<div class="video-grid-cover">'+image+
      '<div class="video-cover-badges">'+(play?'<span class="video-cover-views">'+viewIcon+'<span>'+esc(play)+'</span></span>':'')+
      (video.duration?'<span class="video-duration">'+esc(video.duration)+'</span>':'')+'</div></div>' +
      '<h3 class="video-grid-title">'+esc(video.title||'未命名视频')+'</h3>' +
      '<div class="video-grid-meta"><span class="video-grid-author">'+authorIcon+'<span>'+esc(author)+'</span></span></div></article>';
  }
  function homeLoadingGrid(heading) {
    var cards='';
    for(var i=0;i<6;i++)cards+='<div class="video-grid-skeleton"><span class="skeleton skeleton-grid-cover"></span><span class="skeleton skeleton-grid-title"></span><span class="skeleton skeleton-grid-meta"></span></div>';
    return '<section class="home-feed-section"><div class="home-feed-heading"><h1>'+esc(heading||'为你推荐')+'</h1></div><div class="video-grid home-skeleton-grid" aria-label="正在加载视频">'+cards+'</div></section>';
  }
  function homeParsePanel() {
    var kinds='<option value="video"'+(state.searchCategory==='video'?' selected':'')+'>视频</option>'+
      '<option value="all"'+(state.searchCategory==='all'?' selected':'')+'>综合</option>'+
      '<option value="media_bangumi"'+(state.searchCategory==='media_bangumi'?' selected':'')+'>番剧</option>'+
      '<option value="media_ft"'+(state.searchCategory==='media_ft'?' selected':'')+'>影视</option>'+
      '<option value="bili_user"'+(state.searchCategory==='bili_user'?' selected':'')+'>用户</option>';
    return '<section class="home-parse-panel" aria-label="解析 B 站资源">'+
      '<div class="home-parse-heading"><div><h1>解析资源</h1><p>粘贴分享链接，或搜索视频与 UP 主</p></div></div>'+
      '<form id="homeParseForm" class="home-parse-form">'+
        '<div class="home-parse-input-wrap">'+ICON.search+
          '<input id="homeParseInput" type="search" autocomplete="off" enterkeyhint="search" aria-label="B站链接或搜索关键词" placeholder="粘贴 B 站链接 / BV 号 / 视频标题">'+
          '<button type="button" class="home-paste-button" data-paste-clipboard>粘贴</button></div>'+
        '<div class="home-parse-controls">'+
          '<label class="home-parse-kind"><span>搜索类型</span><select id="homeParseCategory" data-home-category aria-label="搜索类型">'+kinds+'</select></label>'+
          '<button class="home-parse-submit" type="submit">解析 / 搜索</button>'+
        '</div>'+
      '</form></section>';
  }
  function renderHome() {
    header.innerHTML=homeHeader();
    var parsePanel=homeParsePanel();
    var channels='<nav class="home-toolbar" aria-label="视频分区">'+channelList.map(function(ch){
      return '<button class="channel-chip'+(state.channel===ch.id?' active':'')+'" data-channel="'+esc(ch.id)+'"'+
        (state.channel===ch.id?' aria-current="page"':'')+'>'+esc(ch.label)+'</button>';
    }).join('')+'</nav>';
    var activeChannel=channelList.find(function(ch){return ch.id===state.channel;});
    var homeHeading=state.channel==='recommend'?'为你推荐':(activeChannel?activeChannel.label+'内容':'视频内容');
    var feedHeading='<div class="home-feed-heading"><h2>'+esc(homeHeading)+'</h2>'+
      '<button class="home-refresh" data-refresh aria-label="刷新推荐视频">'+ICON.refresh+'</button></div>';
    var body='';
    if(state.feedLoading&&state.feed.length===0)body=homeLoadingGrid(homeHeading);
    else if(state.feedError&&state.feed.length===0)body='<section class="home-feed-section">'+feedHeading+errorPanel('视频暂时无法加载',state.feedError,'refresh')+'</section>';
    else if(!state.feed.length)body='<section class="home-feed-section">'+feedHeading+empty('暂时没有视频','稍后再试，或切换其他分区。','重新加载','refresh')+'</section>';
    else body='<section class="home-feed-section" aria-label="推荐视频">'+feedHeading+
      '<div class="video-grid">'+state.feed.map(homeVideoCard).join('')+'</div></section>'+
      (state.feedHasMore?'<button class="load-more" data-load-more>'+(state.feedLoading?'正在加载…':'继续加载更多视频')+'</button>':'<div class="inline-status">已经到底了</div>');
    content.innerHTML='<div class="home-screen">'+parsePanel+channels+body+'</div>';
    var form=document.getElementById('homeParseForm');
    if(form)form.addEventListener('submit',function(event){
      event.preventDefault();
      var input=document.getElementById('homeParseInput');
      var category=document.getElementById('homeParseCategory');
      var query=input?String(input.value||'').trim():'';
      if(!query){toast('粘贴 B 站链接或输入搜索关键词');if(input)input.focus();return;}
      state.searchCategory=category?category.value:'video';
      openSearch(query);
      search(true);
    });
  }
  function loadFeed(reset) {
    if(state.feedLoading&&!reset)return;
    var token=++state.feedToken;
    if(reset){state.feed=[];state.feedPage=1;state.feedHasMore=true;state.feedError='';}
    if(!state.feedHasMore&&!reset)return;
    state.feedLoading=true;
    if(state.view==='home'&&state.tab===0)renderHome();
    request('home',{channel:state.channel,page:reset?1:state.feedPage+1})
      .then(function(data){
        if(token!==state.feedToken)return;
        var next=Array.isArray(data.videos)?data.videos:[];
        state.feed=reset?next:state.feed.concat(next);
        state.feedPage=Number(data.page)||1;
        state.feedHasMore=!!data.hasMore;
        state.feedLoading=false;state.feedError='';
        if(state.view==='home'&&state.tab===0)renderHome();
      }).catch(function(error){
        if(token!==state.feedToken)return;
        state.feedLoading=false;state.feedError=error.message||'网络请求失败';
        if(state.view==='home'&&state.tab===0)renderHome();
      });
  }

  function openSearch(value) {
    state.view='search';
    if(value!==undefined)state.searchQuery=String(value);
    setSearchExpanded(true);
    renderSearch();
    var input=document.getElementById('searchInput');
    if(input){input.focus();if(input.setSelectionRange)input.setSelectionRange(input.value.length,input.value.length);}
    if(!state.searchQuery)loadHistory();
  }
  function closeSearch() {
    state.view=state.tab===0?'home':(state.tab===1?'downloads':'profile');
    setSearchExpanded(false);render();
  }
  function renderSearch() {
    header.innerHTML=headerTitle('搜索','视频、番剧、影视与创作者',
      '<button class="header-tool" data-close-search>'+ICON.back+'返回</button>');
    var cats='<div class="search-options search-categories" role="tablist" aria-label="搜索内容类型">'+categoryNames.map(function(c){
      var selected=state.searchCategory===c.id;
      return '<button class="search-option'+(selected?' active':'')+'" data-category="'+esc(c.id)+'" role="tab" aria-selected="'+(selected?'true':'false')+'">'+esc(c.label)+'</button>';
    }).join('')+'</div>';
    var sort='<div class="search-options search-sorting" role="group" aria-label="结果排序">'+[
      ['totalrank','综合排序'],['click','最多播放'],['pubdate','最新发布']
    ].map(function(s){var selected=state.searchOrder===s[0];return '<button class="search-option'+(selected?' active':'')+'" data-order="'+s[0]+'" aria-pressed="'+(selected?'true':'false')+'">'+s[1]+'</button>';}).join('')+'</div>';
    var input='<section class="search-panel"><form class="search-form" id="searchForm">' +
      '<div class="search-field"><label class="search-input-wrap">'+ICON.search+'<input id="searchInput" class="search-input" type="search" aria-label="搜索 B 站视频、创作者或分享链接" enterkeyhint="search" value="'+esc(state.searchQuery)+'" placeholder="标题、UP 主或粘贴 B 站链接…" autocomplete="off"></label>' +
      '<button class="search-clear" type="button" data-clear-search aria-label="清除搜索内容"'+(state.searchQuery?'':' hidden')+'>'+ICON.close+'</button></div>' +
      '<button class="search-submit" type="submit">搜索</button></form>'+cats+sort+
      '<div id="historyArea" class="search-history"></div></section>';
    var results='';
    if(state.searchLoading&&!state.searchResults.length)results=loadingRows();
    else if(state.searchError&&!state.searchResults.length)results=errorPanel('搜索失败',state.searchError,'retry-search');
    else if(!state.searchResults.length)results=empty('搜索 B 站内容','输入关键词，或直接粘贴 B 站分享链接。');
    else results='<div class="video-feed search-feed">'+state.searchResults.map(videoRow).join('')+'</div>'+
      (state.searchHasMore?'<button class="load-more" data-search-more>'+(state.searchLoading?'加载中…':'加载更多搜索结果')+'</button>':'<div class="inline-status">已经到底了</div>');
    content.innerHTML='<div class="search-screen">'+input+'<section class="search-results" aria-label="搜索结果"><div class="search-result-heading"><strong>搜索结果</strong><span>'+ (state.searchResults.length?state.searchResults.length+' 条':'')+'</span></div>'+results+'</section></div>';
    var form=document.getElementById('searchForm');
    if(form)form.addEventListener('submit',function(e){e.preventDefault();var field=document.getElementById('searchInput');state.searchQuery=field?field.value.trim():'';search(true);});
    var searchField=document.getElementById('searchInput');
    if(searchField)searchField.addEventListener('input',function(){
      state.searchQuery=this.value;
      var clearButton=content.querySelector('[data-clear-search]');
      if(clearButton)clearButton.hidden=!this.value;
    });
  }
  function loadHistory() {
    request('search_history',{}).then(function(data){
      state.history=Array.isArray(data.items)?data.items:[];
      var panel=document.getElementById('historyArea');
      if(panel)panel.innerHTML=state.history.length
        ? '<div class="search-history-heading"><span>最近搜索</span><button data-clear-history>清空</button></div>' +
          '<div class="search-history-items">' + state.history.slice(0,8).map(function(v){
            return '<button class="search-history-chip" data-history="'+esc(v)+'">'+esc(v)+'</button>';
          }).join('') + '</div>' : '';
    }).catch(function(){});
  }
  function search(reset) {
    if(state.searchLoading&&!reset)return;
    var token=++state.searchToken;
    if(!state.searchQuery.trim()){toast('请输入搜索内容');return;}
    if(reset){
      state.searchResults=[];state.searchPage=1;state.searchHasMore=true;state.searchError='';
      request('save_search_history',{query:state.searchQuery}).catch(function(){});
    }
    if(!state.searchHasMore&&!reset)return;
    state.searchLoading=true;renderSearch();
    request('search',{query:state.searchQuery,page:reset?1:state.searchPage+1,category:state.searchCategory,order:state.searchOrder,duration:state.searchDuration})
      .then(function(data){
        if(token!==state.searchToken)return;
        var list=Array.isArray(data.videos)?data.videos:[];
        state.searchResults=reset?list:state.searchResults.concat(list);
        state.searchPage=Number(data.page)||1;state.searchHasMore=!!data.hasMore;
        state.searchLoading=false;state.searchError='';
        if(state.view==='search')renderSearch();
      }).catch(function(error){
        if(token!==state.searchToken)return;
        state.searchLoading=false;state.searchError=error.message||'搜索失败';
        if(state.view==='search')renderSearch();
      });
  }
  function openVideo(index) {
    var video=(state.view==='search'?state.searchResults:state.feed)[Number(index)];
    if(!video){toast('视频信息不可用');return;}
    request('open_video',video).catch(function(error){toast(error.message||'打开视频失败');});
  }

  function statusLabel(task) { return statusNames[task.status]||'等待中'; }
  function renderTask(task,index) {
    var rawPct=Math.max(0,Math.min(100,Number(task.progress)||0));
    var pct=task.status==='completed'?100:rawPct;
    var downloaded=Math.max(0,Number(task.downloadedBytes)||0);
    var total=Math.max(0,Number(task.totalBytes)||0);
    var output=Math.max(0,Number(task.outputBytes)||0);
    var speed=Math.max(0,Number(task.speed)||0);
    var cover=imageUrl(task.cover);
    var image=cover
      ? '<img src="'+esc(cover)+'" alt="" loading="lazy" decoding="async" data-image-type="task">'
      : '<span class="task-cover-placeholder">暂无封面</span>';
    var primaryAction='details';
    var primaryLabel='查看详情';
    var primaryIcon=ICON.info;
    if(task.status==='downloading'||task.status==='queued'){
      primaryAction='pause';primaryLabel='暂停';primaryIcon=ICON.pause;
    }else if(task.status==='paused'||task.status==='failed'){
      primaryAction='resume';primaryLabel='继续';primaryIcon=ICON.play;
    }else if(task.status==='completed'&&task.saved){
      primaryAction='details';primaryLabel='下载详情';primaryIcon=ICON.info;
    }
    var ringClass=task.status==='failed'?'failed':(task.status==='completed'?'completed':'');
    var menuOpen=String(state.openTaskMenuId||'')===String(task.id);
    var menu='<div class="task-menu" data-task-menu role="group" aria-label="更多任务操作"'+(menuOpen?'':' hidden')+'>' +
      '<button data-task-action="details" data-task-id="'+esc(task.id)+'">下载详情</button>';
    if(task.status==='failed')menu+='<button data-task-action="reparse" data-task-id="'+esc(task.id)+'">重新解析</button>';
    menu+='<button class="task-menu-danger" data-confirm-delete="'+esc(task.id)+'" data-has-file="'+(task.saved?'1':'0')+'">删除任务</button></div>';
    var transferLabel=total>0
      ? fmtSize(downloaded)+' / '+fmtSize(total)
      : (output>0?fmtSize(output):(task.size||'等待文件大小'));
    var speedLabel=speed>0?fmtSize(speed)+'/s':(task.status==='downloading'?'正在连接':'');
    var stage=String(task.detail||'').trim();
    var showStage=!!stage&&task.status!=='failed'&&task.status!=='completed'&&stage!==statusLabel(task);
    var progressClass=task.status==='completed'?'completed':(task.status==='failed'?'failed':'');
    var seconds=Math.max(0,Number(task.durationSeconds)||0);
    var duration=seconds>0?Math.floor(seconds/60)+':'+String(seconds%60).padStart(2,'0'):'';
    var meta=[task.quality,task.uploader,duration].filter(function(value){return String(value||'').trim();}).map(function(value){return '<span>'+esc(value)+'</span>';}).join('<i aria-hidden="true">·</i>');
    var shareIcon='<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 15V3m-5 5 5-5 5 5M5 13v7h14v-7"/></svg>';
    var primaryControl=task.status==='completed'
      ? '<span class="task-completed-mark" role="img" aria-label="已完成"><svg viewBox="0 0 24 24" aria-hidden="true"><path d="m5 12 4.5 4.5L19 7"/></svg></span>'
      : '<button class="task-primary-action task-progress-action '+ringClass+'" data-task-action="'+primaryAction+'" data-task-id="'+esc(task.id)+'" aria-label="'+esc(primaryLabel)+'" title="'+esc(primaryLabel)+'" style="--task-progress:'+pct+'%"><span class="task-ring-inner"><span class="task-action-icon">'+primaryIcon+'</span></span></button>';
    var actions=task.status==='completed'&&task.saved
      ? '<button class="task-inline-action primary" data-task-action="open" data-task-id="'+esc(task.id)+'">'+ICON.play+'<span>打开视频</span></button><button class="task-inline-action" data-task-action="share" data-task-id="'+esc(task.id)+'">'+shareIcon+'<span>分享</span></button>'
      : '';
    return '<article class="task-card" data-task-status="'+esc(task.status)+'">' +
      '<div class="task-head"><div class="task-cover">'+image+'</div>' +
      '<div class="task-main"><div class="task-title-row"><h3 class="task-title">'+esc(task.title||'下载任务')+'</h3>' +
      '<span class="task-state '+esc(task.status)+'">'+statusLabel(task)+'</span></div>' +
      '<div class="task-meta">'+meta+'</div></div>' +
      primaryControl+'</div>' +
      '<div class="task-transfer-line"><strong>'+esc(transferLabel)+'</strong><span>'+esc(speedLabel)+'</span></div>' +
      '<div class="task-progress '+progressClass+'" role="progressbar" aria-label="下载进度" aria-valuemin="0" aria-valuemax="100" aria-valuenow="'+pct+'"><span style="width:'+pct+'%"></span></div>' +
      '<div class="task-progress-meta"><span class="task-stage">'+(showStage?esc(stage):esc(task.status==='completed'?'文件已保存':statusLabel(task)))+'</span><strong>'+pct+'%</strong>' +
      '<div class="task-more-wrap"><button class="task-more-button" data-task-menu-toggle data-task-id="'+esc(task.id)+'" aria-label="更多操作" aria-haspopup="true" aria-expanded="'+(menuOpen?'true':'false')+'">'+ICON.more+'</button>'+menu+'</div></div>' +
      (task.status==='failed'&&stage?'<p class="task-error-inline" role="alert"><strong>失败原因</strong><span>'+esc(stage)+'</span></p>':'')+
      (actions?'<div class="task-inline-actions">'+actions+'</div>':'')+
      '</article>';
  }

  function filteredTasks() {
    return state.tasks.filter(function(t){
      if(state.downloadFilter==='all')return true;
      if(state.downloadFilter==='downloading')return t.status==='downloading'||t.status==='queued';
      return t.status===state.downloadFilter;
    });
  }
  function loadingTaskRows() {
    var rows='';
    for(var i=0;i<3;i++){
      rows+='<article class="task-card task-skeleton" aria-hidden="true"><div class="task-head"><span class="task-cover skeleton"></span><div class="task-main"><span class="skeleton task-skeleton-title"></span><span class="skeleton task-skeleton-meta"></span></div></div><span class="skeleton task-skeleton-progress"></span><div class="task-actions"><span class="skeleton task-skeleton-action"></span></div></article>';
    }
    return '<div class="task-list task-list-loading" aria-label="正在读取下载任务" aria-busy="true">'+rows+'</div>';
  }
  function renderDownloads() {
    header.innerHTML=headerTitle('下载','任务进度与已保存文件');
    var downloading=state.tasks.filter(function(t){return t.status==='downloading'||t.status==='queued';}).length;
    var completed=state.tasks.filter(function(t){return t.status==='completed';}).length;
    var failed=state.tasks.filter(function(t){return t.status==='failed';}).length;
    var totalSpeed=state.tasks.reduce(function(sum,task){return sum+(task.status==='downloading'?Math.max(0,Number(task.speed)||0):0);},0);
    var summary='<div class="download-summary" aria-label="下载状态概览">' +
      '<div class="download-summary-state"><span>正在下载</span><strong>'+downloading+' <small>项</small></strong></div>' +
      '<div class="download-summary-speed"><span>总速度</span><strong>'+(totalSpeed>0?esc(fmtSize(totalSpeed)+'/s'):'—')+'</strong></div>' +
      '<div class="download-summary-result"><span>已完成</span><strong>'+completed+'</strong><i>·</i><span>失败</span><strong>'+failed+'</strong></div></div>';
    var filters=[['all','全部'],['downloading','进行中'],['completed','已完成'],['failed','失败'],['paused','已暂停']];
    var tabs='<div class="download-filter" role="tablist" aria-label="下载任务筛选">'+filters.map(function(f){
      return '<button class="filter-chip'+(state.downloadFilter===f[0]?' active':'')+'" data-download-filter="'+f[0]+'" role="tab" aria-selected="'+(state.downloadFilter===f[0]?'true':'false')+'">'+f[1]+'</button>';
    }).join('')+'</div>';
    var contextualAction=state.downloadFilter==='failed'&&failed
      ? '<button class="download-toolbar-action" data-action="retry-failed">重试失败</button>'
      : (state.downloadFilter==='completed'&&completed
        ? '<button class="download-toolbar-action" data-action="clear-completed">清理已完成</button>' : '');
    var tools='<div class="download-toolbar"><div class="download-toolbar-copy"><strong>'+(state.downloadFilter==='all'?'全部任务':(state.downloadFilter==='downloading'?'正在进行':(state.downloadFilter==='completed'?'已完成':(state.downloadFilter==='failed'?'失败任务':'已暂停'))))+'</strong><span>'+state.tasks.length+' 个</span></div>'+contextualAction+'</div>';
    var list=filteredTasks();
    if(state.openTaskMenuId!==null&&!list.some(function(task){return String(task.id)===String(state.openTaskMenuId);}))state.openTaskMenuId=null;
    var staleError=state.tasksError&&state.tasks.length?'<div class="inline-status" role="alert">任务列表更新失败：'+esc(state.tasksError)+' <button data-refresh>重试</button></div>':'';
    var body=state.tasksLoading&&!state.tasks.length?loadingTaskRows():
      (state.tasksError&&!state.tasks.length?errorPanel('下载任务读取失败',state.tasksError,'refresh'):
      (!list.length?empty('没有找到下载任务',state.downloadFilter==='all'?'从首页选择视频并解析后，下载任务会出现在这里。':'这个分类暂时没有任务。',state.downloadFilter==='all'?'去解析视频':'','go-home'):
        '<div class="task-list">'+list.map(renderTask).join('')+'</div>'));
    content.innerHTML='<div class="downloads-screen"><section class="download-overview" aria-label="下载概览">'+summary+tabs+tools+'</section><section class="download-content" aria-label="下载任务">'+staleError+body+'</section></div>';
  }
  function loadDownloads() {
    if(state.tasksLoading)return;
    state.tasksLoading=true;state.tasksError='';if(state.view==='downloads'&&state.tab===1)renderDownloads();
    request('downloads',{}).then(function(data){
      state.tasks=Array.isArray(data.tasks)?data.tasks:[];
      state.tasksLoading=false;state.tasksError='';
      if(state.view==='downloads'&&state.tab===1)renderDownloads();
    }).catch(function(error){
      state.tasksLoading=false;state.tasksError=error.message||'下载列表加载失败';
      if(state.view==='downloads'&&state.tab===1)renderDownloads();
    });
  }
  function showTaskDetails(id) {
    var task=state.tasks.find(function(item){return item.id===id;});
    if(!task){toast('任务信息已不存在');return;}
    var rows=[
      ['状态',statusLabel(task)],
      ['画质',task.quality||'—'],
      ['作者',task.uploader||'—'],
      ['进度',Math.max(0,Math.min(100,Number(task.progress)||0))+'%'],
      ['已下载',fmtSize(task.downloadedBytes)||'—'],
      ['总大小',fmtSize(task.totalBytes)||'—'],
      ['实时速度',Number(task.speed)>0?fmtSize(task.speed)+'/s':'—'],
      ['成品大小',fmtSize(task.outputBytes)||task.size||'—']
    ];
    var table=rows.map(function(row){return '<div class="task-detail-row"><span>'+esc(row[0])+'</span><strong>'+esc(row[1])+'</strong></div>';}).join('');
    modalLayer.hidden=false;
    modalLayer.innerHTML='<div class="modal-card task-detail-modal"><h2>下载任务详情</h2>' +
      '<p class="task-detail-modal-title">'+esc(task.title)+'</p><div class="task-detail-table">'+table+'</div>' +
      (task.detail?'<p class="task-error-message">'+esc(task.detail)+'</p>':'')+
      '<div class="modal-actions"><button class="primary" data-modal-close>完成</button></div></div>';
  }
  function taskAction(action,id,extra) {
    if(action==='details'){showTaskDetails(id);return;}
    request('task_action',Object.assign({action:action,id:id},extra||{})).then(function(){
      if(action!=='open'&&action!=='share'&&action!=='reparse'){
        setTimeout(loadDownloads,300);
      }
    }).catch(function(error){toast(error.message||'操作失败');});
  }
  function confirmDelete(id,hasFile) {
    var buttons='<button data-modal-close>取消</button><button class="primary" data-delete-record="'+esc(id)+'">只删任务</button>';
    if(hasFile)buttons+='<button class="primary" data-delete-file="'+esc(id)+'">同时删源文件</button>';
    modalLayer.hidden=false;
    modalLayer.innerHTML='<div class="modal-card"><h2>删除下载记录</h2><p>可以只删除任务记录，也可以同时删除已保存的视频文件。删除文件后无法恢复。</p><div class="modal-actions">'+buttons+'</div></div>';
  }
  function closeModal(){modalLayer.hidden=true;modalLayer.innerHTML='';}
  function closeTaskMenus() {
    state.openTaskMenuId=null;
    Array.prototype.forEach.call(content.querySelectorAll('[data-task-menu]'),function(menu){menu.hidden=true;});
    Array.prototype.forEach.call(content.querySelectorAll('[data-task-menu-toggle]'),function(button){button.setAttribute('aria-expanded','false');});
  }
  function toggleTaskMenu(button) {
    var card=button.closest('.task-card');
    if(!card)return;
    var menu=card.querySelector('[data-task-menu]');
    if(!menu)return;
    var id=button.getAttribute('data-task-id');
    var shouldOpen=state.openTaskMenuId===null||String(state.openTaskMenuId)!==String(id);
    closeTaskMenus();
    if(shouldOpen)state.openTaskMenuId=id;
    menu.hidden=!shouldOpen;
    button.setAttribute('aria-expanded',shouldOpen?'true':'false');
  }

  function renderProfile() {
    header.innerHTML=headerTitle('我的','');
    if(state.profileLoading&&!state.account){
      content.innerHTML='<div class="profile-screen"><section class="profile-main">' +
        '<section class="profile-overview profile-loading">' +
        '<div class="profile-identity"><div class="skeleton profile-avatar-skeleton"></div>' +
        '<div class="profile-copy-skeleton"><span class="skeleton"></span><span class="skeleton"></span></div></div>' +
        '<div class="profile-metrics"><div class="skeleton profile-metric-skeleton"></div><div class="skeleton profile-metric-skeleton"></div></div></section>' +
        '<div class="profile-shortcuts-skeleton"><span class="skeleton"></span><span class="skeleton"></span><span class="skeleton"></span></div>' +
        '</section><section class="profile-settings"><h2 class="settings-section-title">下载设置</h2>' +
        '<div class="settings-disclosure-skeleton"><span class="skeleton"></span><span class="skeleton"></span></div></section></div>';
      return;
    }

    var a=state.account||{name:'未登录',status:'尚未连接 B 站账号',loggedIn:false};
    var avatar=imageUrl(a.avatar);
    var avatarHtml=avatar?'<img src="'+esc(avatar)+'" alt="" data-image-type="avatar">':esc((a.name||'B').charAt(0));
    var savedTasks=state.tasks.filter(function(task){return !!task.saved;});
    var savedBytes=0,unknownSizes=false;
    savedTasks.forEach(function(task){
      var size=Number(task.outputBytes)||0;
      if(size>0)savedBytes+=size;else unknownSizes=true;
    });
    var storageValue=!state.profileStatsReady?(state.profileStatsLoading?'统计中':'暂不可用'):
      (!savedTasks.length?'0 B':(unknownSizes?(savedBytes>0?'≥ '+fmtSize(savedBytes):'部分未知'):(fmtSize(savedBytes)||'0 B')));
    var runningCount=state.tasks.filter(function(task){
      return task.status==='downloading'||task.status==='queued';
    }).length;
    var runningValue=!state.profileStatsReady?(state.profileStatsLoading?'…':'—'):String(runningCount);
    var accountStatus=a.status|| (a.loggedIn?'B 站账号已连接':'尚未连接 B 站账号');
    var accountMeta=(Number(a.mid)>0?'<span class="profile-uid">UID '+esc(a.mid)+'</span>':'')+
      (a.signature?'<span class="profile-signature">'+esc(a.signature)+'</span>':'');
    var accountAction=a.loggedIn?'account-center':'login';
    var card='<section class="profile-overview">' +
      '<div class="profile-identity"><div class="profile-avatar">'+avatarHtml+'</div>' +
      '<div class="profile-account"><strong>'+esc(a.name||'B站用户')+'</strong><span>'+esc(accountStatus)+'</span></div>' +
      '<button class="profile-account-action" data-action="'+accountAction+'">'+(a.loggedIn?'账号中心':'授权登录')+ICON.chevron+'</button></div>' +
      (accountMeta?'<div class="profile-account-meta">'+accountMeta+'</div>':'')+
      '<div class="profile-metrics">' +
      '<div class="profile-metric"><strong>'+esc(storageValue)+'</strong><span>已保存占用 · '+savedTasks.length+' 个文件</span></div>' +
      '<div class="profile-metric"><strong>'+esc(runningValue)+'</strong><span>进行中任务</span></div></div>' +
      (state.profileStatsError?'<p class="profile-stats-note">下载统计暂不可用，<button data-refresh>重新读取</button></p>':'')+
      '</section>';

    var shortcuts='<section class="profile-content-section"><h2 class="profile-section-heading">下载管理</h2>' +
      '<nav class="profile-shortcuts" aria-label="下载任务快捷筛选">' +
      '<button class="profile-shortcut" data-action="download-all"><span class="profile-shortcut-icon">'+ICON.history+'</span><span class="profile-shortcut-copy"><strong>全部任务</strong><small>查看下载队列与任务记录</small></span>'+ICON.chevron+'</button>' +
      '<button class="profile-shortcut" data-action="download-completed"><span class="profile-shortcut-icon">'+ICON.play+'</span><span class="profile-shortcut-copy"><strong>已完成</strong><small>打开或分享已保存的视频</small></span>'+ICON.chevron+'</button>' +
      '<button class="profile-shortcut" data-action="download-failed"><span class="profile-shortcut-icon">'+ICON.close+'</span><span class="profile-shortcut-copy"><strong>失败任务</strong><small>查看失败原因并重新处理</small></span>'+ICON.chevron+'</button>' +
      '</nav></section>';

    var s=state.settings||{};
    function selectRow(label,desc,key,options,index){
      return '<div class="setting-row"><div class="setting-copy"><strong>'+esc(label)+'</strong><span>'+esc(desc||'')+'</span></div>' +
        '<div class="setting-control"><select class="setting-select" aria-label="'+esc(label)+'" data-setting="'+esc(key)+'">'+
        options.map(function(v,i){return '<option value="'+i+'"'+(i===Number(index)?' selected':'')+'>'+esc(v)+'</option>';}).join('')+
        '</select></div></div>';
    }
    function switchRow(label,desc,key,value){
      return '<div class="setting-row"><div class="setting-copy"><strong>'+esc(label)+'</strong><span>'+esc(desc||'')+'</span></div>' +
        '<button class="switch '+(value?'on':'')+'" data-toggle-setting="'+esc(key)+'" data-value="'+(value?'1':'0')+'" role="switch" aria-checked="'+(value?'true':'false')+'" aria-label="'+esc(label)+'"></button></div>';
    }
    function textSelectRow(label,desc,key,options,current) {
      return '<div class="setting-row"><div class="setting-copy"><strong>'+esc(label)+'</strong><span>'+esc(desc||'')+'</span></div>' +
        '<div class="setting-control"><select class="setting-select" aria-label="'+esc(label)+'" data-setting-string="'+esc(key)+'">' +
        options.map(function(value){return '<option value="'+esc(value)+'"'+(value===current?' selected':'')+'>'+esc(value)+'</option>';}).join('') +
        '</select></div></div>';
    }
    function disclosure(title,summary,body,open){
      return '<details class="settings-disclosure"'+(open?' open':'')+'><summary class="settings-disclosure-summary">' +
        '<span class="settings-disclosure-copy"><strong>'+esc(title)+'</strong><small>'+esc(summary)+'</small></span>' +
        '<span class="settings-disclosure-chevron" aria-hidden="true"></span></summary><div class="settings-disclosure-body">'+body+'</div></details>';
    }

    var accountAction='<button class="setting-link" data-action="'+(a.loggedIn?'account-center':'login')+'"><span>'+(a.loggedIn?'账号中心':'授权登录')+'</span><em>'+(a.loggedIn?'管理已连接账号':'扫码连接 B 站账号')+' '+ICON.chevron+'</em></button>';
    var auth='';
    var quality=selectRow('默认画质','下载时优先选择的清晰度','quality',qualityNames,s.qualityIndex||0);
    var concurrency=selectRow('下载连接数','连接越多不一定越快，过高可能被限流','concurrent',connectionNames,s.concurrencyIndex===undefined?8:s.concurrencyIndex);
    var duplicate=selectRow('同名文件处理','保存位置存在同名文件时','duplicate_file_policy',['自动添加序号','保留原文件名'],s.duplicateFilePolicyIndex||0);
    var basic=disclosure('下载偏好','默认画质、连接数、文件冲突',quality+concurrency+
      switchRow('仅 Wi-Fi 下载','移动网络下不自动开始下载','wifi_only',!!s.wifiOnly)+duplicate,true);

    var codec=selectRow('优先视频编码','只影响同画质下的编码选择','preferred_video_codec',['自动（兼容优先）','AVC / H.264','HEVC / H.265','AV1'],s.preferredVideoCodecIndex||0);
    var batch=selectRow('批量画质不一致','视频无法达到所选清晰度时的处理方式','batch_quality_mismatch',['自动降级','询问后继续','跳过该视频'],s.batchQualityMismatchIndex||0);
    var mp4=textSelectRow('MP4 容器扩展名','只修改保存扩展名，不改变编码','mp4_output_extension',['mp4','m4v','mpeg4'],s.mp4OutputExtension||'mp4');
    var flv=textSelectRow('FLV 容器扩展名','只修改保存扩展名，不改变编码','flv_output_extension',['flv','blv','hlv'],s.flvOutputExtension||'flv');
    var media=disclosure('媒体与文件','编码、附加内容、文件名',
      codec+batch+
      switchRow('默认下载封面','保存视频时同时保存封面','default_download_cover',!!s.defaultDownloadCover)+
      switchRow('默认下载弹幕','保存时附带弹幕数据','default_download_danmaku',!!s.defaultDownloadDanmaku)+
      switchRow('默认下载字幕','有字幕时同时保存字幕文件','default_download_subtitles',!!s.defaultDownloadSubtitles)+
      mp4+flv+
      '<div class="setting-row setting-template-row"><div class="setting-copy"><strong>视频文件名模板</strong><span>支持 AV 号、标题、分 P 标题和序号变量</span></div>' +
      '<input class="setting-text template-input" id="videoNameTemplate" aria-label="视频文件名模板" value="'+esc(s.videoNameTemplate||'AV{AID}-{VideoName}-{Page}')+'" data-template-value="file_name_template_video"></div>'+
      '<div class="setting-row setting-template-row"><div class="setting-copy"><strong>音频文件名模板</strong><span>独立设置音频保存名称</span></div>' +
      '<input class="setting-text template-input" id="audioNameTemplate" aria-label="音频文件名模板" value="'+esc(s.audioNameTemplate||'AV{AID}-{VideoName}-音频-{Page}')+'" data-template-value="file_name_template_audio"></div>'+
      '<div class="setting-row setting-template-row"><div class="setting-copy"><strong>合并文件名模板</strong><span>用于音视频合并后的成品</span></div>' +
      '<input class="setting-text template-input" id="mixedNameTemplate" aria-label="合并文件名模板" value="'+esc(s.mixedNameTemplate||'AV{AID}-{VideoName}-{Page}')+'" data-template-value="file_name_template_mixed"></div>',false);

    var source=selectRow('下载线路','自动选择可用的 B 站视频服务器','download_source_mode',['默认线路','自动探测','自定义服务器'],s.downloadSourceMode===undefined?1:s.downloadSourceMode);
    var retries=selectRow('失败重试次数','下载中断后自动重试','download_retry_count',['不重试','1 次','3 次','5 次'],({0:0,1:1,3:2,5:3})[s.downloadRetryCount]||0);
    var network=disclosure('连接与重试','下载线路、地址刷新、失败恢复',
      source+
      switchRow('自动刷新失效地址','下载地址失效时重新获取','auto_refresh_expired_urls',s.autoRefreshExpiredUrls!==false)+
      retries+
      (Number(s.downloadSourceMode)===2
        ? '<div class="setting-row setting-text-row"><div class="setting-copy"><strong>自定义服务器地址</strong><span>只支持 bilivideo.com 或 akamaized.net 域名</span></div>' +
          '<div class="setting-control"><input class="setting-text" id="customSourceHost" aria-label="自定义下载服务器地址" value="'+esc(s.downloadSourceHost||'')+'" placeholder="upos-sz-mirrorali.bilivideo.com"></div>' +
          '<button class="small-save" data-save-setting="download_source_custom_host" data-input-id="customSourceHost">保存</button></div>'
        : ''),false);

    var updates=s.autoCheckUpdate!==false;
    var storage=disclosure('保存与维护','文件目录和应用维护',
      '<button class="setting-link" data-action="choose-directory"><span>下载保存目录</span><em>'+esc(s.downloadPath||'Download/BiliDl')+' '+ICON.chevron+'</em></button>'+
      switchRow('自动检查更新','启动时检查 GitHub Releases','auto_check_update',updates)+
      '<button class="setting-link" data-action="clear-cache"><span>清理临时缓存</span><em>不会删除已保存的视频 '+ICON.chevron+'</em></button>',false);
    var about=disclosure('关于 BiliDl','项目与版本',
      '<button class="setting-link" data-action="repository"><span>GitHub 项目</span><em>查看源代码 '+ICON.chevron+'</em></button>'+
      '<button class="setting-link" data-action="check-updates"><span>检查应用更新</span><em>查看最新版本 '+ICON.chevron+'</em></button>',false);
    content.innerHTML='<div class="profile-screen"><section class="profile-main">'+card+shortcuts+'</section><section class="profile-settings"><h2 class="settings-section-title">下载设置</h2>'+basic+media+network+storage+about+'</section></div>';
  }
  function loadProfile() {
    if(state.profileLoading||state.profileStatsLoading)return;
    state.profileLoading=true;
    state.profileStatsLoading=true;
    state.profileStatsError='';
    renderProfile();
    request('account',{}).then(function(data){
      state.account=data.account||{};
      state.settings=data.settings||{};
      state.profileLoading=false;
      if(state.view==='profile'&&state.tab===2)renderProfile();
    }).catch(function(error){
      state.profileLoading=false;
      if(!state.account)state.account={name:'账号信息暂不可用',status:error.message||'读取失败',loggedIn:false};
      if(state.view==='profile'&&state.tab===2){toast(error.message||'读取设置失败');renderProfile();}
    });
    request('downloads',{}).then(function(data){
      state.tasks=Array.isArray(data.tasks)?data.tasks:[];
      state.profileStatsReady=true;
      state.profileStatsLoading=false;
      state.profileStatsError='';
      if(state.view==='profile'&&state.tab===2)renderProfile();
    }).catch(function(error){
      state.profileStatsLoading=false;
      state.profileStatsError=error.message||'读取下载统计失败';
      if(state.view==='profile'&&state.tab===2)renderProfile();
    });
  }
  function updateSetting(key,value) {
    request('setting',{key:key,value:value}).then(function(){
      var fields={
        quality:'qualityIndex',concurrent:'concurrencyIndex',wifi_only:'wifiOnly',
        auto_check_update:'autoCheckUpdate',auto_refresh_expired_urls:'autoRefreshExpiredUrls',
        default_download_cover:'defaultDownloadCover',default_download_danmaku:'defaultDownloadDanmaku',
        default_download_subtitles:'defaultDownloadSubtitles',download_retry_count:'downloadRetryCount',
        preferred_video_codec:'preferredVideoCodecIndex',batch_quality_mismatch:'batchQualityMismatchIndex',
        download_source_mode:'downloadSourceMode',duplicate_file_policy:'duplicateFilePolicyIndex',
        mp4_output_extension:'mp4OutputExtension',flv_output_extension:'flvOutputExtension',
        download_source_custom_host:'downloadSourceHost',
        file_name_template_video:'videoNameTemplate',file_name_template_audio:'audioNameTemplate',
        file_name_template_mixed:'mixedNameTemplate'
      };
      if(state.settings&&fields[key])state.settings[fields[key]]=value;
      toast('设置已保存');
    }).catch(function(error){toast(error.message||'设置保存失败');});
  }

  function handleAction(action) {
    switch(action){
      case 'refresh':
        if(state.tab===0)loadFeed(true);else if(state.tab===1)loadDownloads();else loadProfile();
        break;
      case 'go-home':
        switchTab(0);
        break;
      case 'retry-search':search(true);break;
      case 'login':request('login',{}).catch(function(e){toast(e.message);});break;
      case 'account-center':request('account_center',{}).catch(function(e){toast(e.message);});break;
      case 'choose-directory':request('choose_directory',{}).then(function(){loadProfile();}).catch(function(e){toast(e.message);});break;
      case 'repository':request('repository',{}).catch(function(e){toast(e.message);});break;
      case 'check-updates':request('check_updates',{}).catch(function(e){toast(e.message);});break;
      case 'clear-cache':confirmAction('清理临时缓存','清理临时缓存不会删除已下载的视频文件。',function(){request('clear_cache',{}).then(function(){toast('已执行缓存清理');}).catch(function(e){toast(e.message);});});break;
      case 'download-all':state.downloadFilter='all';switchTab(1);break;
      case 'download-completed':state.downloadFilter='completed';switchTab(1);break;
      case 'download-failed':state.downloadFilter='failed';switchTab(1);break;
      case 'clear-completed':confirmAction('清理已完成任务','这会移除已完成任务记录，不会删除已保存的视频文件。',function(){request('clear_completed',{}).then(loadDownloads).catch(function(e){toast(e.message);});});break;
      case 'retry-failed':request('retry_failed',{}).then(loadDownloads).catch(function(e){toast(e.message);});break;
    }
  }
  function confirmAction(title,message,callback) {
    modalLayer.hidden=false;
    modalLayer.innerHTML='<div class="modal-card"><h2>'+esc(title)+'</h2><p>'+esc(message)+'</p><div class="modal-actions"><button data-modal-close>取消</button><button class="primary" data-confirm-action>确认</button></div></div>';
    modalLayer.querySelector('[data-confirm-action]').addEventListener('click',function(){closeModal();callback();});
  }

  function onClick(event) {
    var t=event.target.closest('button,article,[data-video]');
    if(!t)return;
    if(!t.closest('.task-actions'))closeTaskMenus();
    if(t.hasAttribute('data-tab')){switchTab(t.getAttribute('data-tab'));return;}
    if(t.hasAttribute('data-refresh')){handleAction('refresh');return;}
    if(t.hasAttribute('data-open-search')){openSearch();return;}
    if(t.hasAttribute('data-paste-clipboard')){
      var pasteInput=document.getElementById('homeParseInput');
      request('read_clipboard',{}).then(function(data){
        var pasted=String(data&&data.text||'').trim();
        if(!pasted){toast('剪贴板没有可粘贴的文本');return;}
        if(pasteInput){pasteInput.value=pasted;pasteInput.focus();}
        toast('已粘贴剪贴板内容');
      }).catch(function(error){toast(error.message||'读取剪贴板失败');});
      return;
    }
    if(t.hasAttribute('data-close-search')){closeSearch();return;}
    if(t.hasAttribute('data-clear-search')){
      state.searchQuery='';
      var searchInput=document.getElementById('searchInput');
      if(searchInput){searchInput.value='';searchInput.focus();}
      t.hidden=true;
      return;
    }
    if(t.hasAttribute('data-channel')){
      state.channel=t.getAttribute('data-channel');loadFeed(true);renderHome();return;
    }
    if(t.hasAttribute('data-load-more')){loadFeed(false);return;}
    if(t.hasAttribute('data-search-more')){search(false);return;}
    if(t.hasAttribute('data-category')){
      state.searchCategory=t.getAttribute('data-category');renderSearch();return;
    }
    if(t.hasAttribute('data-order')){
      state.searchOrder=t.getAttribute('data-order');renderSearch();search(true);return;
    }
    if(t.hasAttribute('data-history')){
      state.searchQuery=t.getAttribute('data-history');renderSearch();search(true);return;
    }
    if(t.hasAttribute('data-clear-history')){
      request('clear_search_history',{}).then(function(){state.history=[];loadHistory();toast('已清空搜索历史');})
        .catch(function(e){toast(e.message||'清空失败');});return;
    }
    if(t.hasAttribute('data-video')){openVideo(t.getAttribute('data-video'));return;}
    if(t.hasAttribute('data-download-filter')){
      state.downloadFilter=t.getAttribute('data-download-filter');renderDownloads();return;
    }
    if(t.hasAttribute('data-save-setting')){
      var input=document.getElementById('customSourceHost');
      updateSetting(t.getAttribute('data-save-setting'),input?input.value.trim():'');return;
    }
    if(t.hasAttribute('data-task-menu-toggle')){toggleTaskMenu(t);return;}
    if(t.hasAttribute('data-task-action')){
      closeTaskMenus();taskAction(t.getAttribute('data-task-action'),t.getAttribute('data-task-id'));return;
    }
    if(t.hasAttribute('data-confirm-delete')){
      closeTaskMenus();confirmDelete(t.getAttribute('data-confirm-delete'),t.getAttribute('data-has-file')==='1');return;
    }
    if(t.hasAttribute('data-delete-record')||t.hasAttribute('data-delete-file')){
      var id=t.getAttribute('data-delete-record')||t.getAttribute('data-delete-file');
      var file=t.hasAttribute('data-delete-file');closeModal();taskAction('delete',id,{deleteFile:file});return;
    }
    if(t.hasAttribute('data-modal-close')){closeModal();return;}
    if(t.hasAttribute('data-action')){handleAction(t.getAttribute('data-action'));return;}
    if(t.hasAttribute('data-save-setting')){
      var settingKey=t.getAttribute('data-save-setting');
      var inputId=t.getAttribute('data-input-id');
      var field=inputId?document.getElementById(inputId):null;
      if(!field){toast('设置输入框不可用');return;}
      updateSetting(settingKey,String(field.value||'').trim());return;
    }
    if(t.hasAttribute('data-toggle-setting')){
      var key=t.getAttribute('data-toggle-setting'),current=t.getAttribute('data-value')==='1';
      updateSetting(key,!current);t.classList.toggle('on',!current);t.setAttribute('data-value',!current?'1':'0');t.setAttribute('aria-checked',String(!current));return;
    }
  }
  function onChange(event) {
    var t=event.target;
    if(t&&t.matches('[data-home-category]')){
      state.searchCategory=t.value;
    }
    if(t&&t.matches('[data-setting]')){
      var key=t.getAttribute('data-setting'),value=Number(t.value);
      if(key==='download_retry_count')value=[0,1,3,5][value]||0;
      updateSetting(key,value);
    }
    if(t&&t.matches('[data-setting-string]')){
      updateSetting(t.getAttribute('data-setting-string'),t.value);
    }
    if(t&&t.matches('[data-template-value]')){
      updateSetting(t.getAttribute('data-template-value'),t.value);
    }
  }
  function onKeyDown(event) {
    var target=event.target;
    if(event.key==='Escape'){
      var taskMenu=target&&target.closest('[data-task-menu]');
      var taskToggle=target&&target.closest('[data-task-menu-toggle]');
      if(taskMenu||(taskToggle&&taskToggle.getAttribute('aria-expanded')==='true')){
        event.preventDefault();
        var returnTo=taskMenu?taskMenu.parentNode.querySelector('[data-task-menu-toggle]'):taskToggle;
        closeTaskMenus();
        if(returnTo&&returnTo.focus)returnTo.focus();
        return;
      }
    }
    if((event.key==='Enter'||event.key===' ')&&target&&target.matches('[data-video]')){
      event.preventDefault();openVideo(target.getAttribute('data-video'));
    }
  }
  function onScroll() {
    if(state.view==='search'&&state.searchHasMore&&!state.searchLoading){
      var bottom=window.scrollY+window.innerHeight;
      if(bottom>document.documentElement.scrollHeight-380)search(false);
    }else if(state.view==='home'&&state.feedHasMore&&!state.feedLoading){
      var edge=window.scrollY+window.innerHeight;
      if(edge>document.documentElement.scrollHeight-440)loadFeed(false);
    }
  }

  window.BiliHtmlSelectTab=function(index){if(state.tab!==Number(index))switchTab(index);};
  window.BiliHtmlOpenSearch=function(){openSearch();};
  window.BiliHtmlCloseSearch=function(){closeSearch();};
  window.BiliHtmlSubmitSharedLink=function(value){openSearch(value);search(true);};
  window.BiliHtmlRefreshProfile=function(){if(state.tab===2)loadProfile();};
  window.BiliHtmlRefreshDownloads=function(){if(state.tab===1)loadDownloads();};
  document.addEventListener('error',function(event){
    var img=event.target;
    if(!img||img.tagName!=='IMG'||img.getAttribute('data-fallback-done'))return;
    img.setAttribute('data-fallback-done','1');
    if(!img.parentNode)return;
    var fallback=document.createElement('span');
    var type=img.getAttribute('data-image-type');
    fallback.className='image-missing '+(type==='avatar'?'avatar-missing':'');
    fallback.textContent=type==='avatar'
      ? ((state.account&&state.account.name)||'B').trim().charAt(0)
      : '封面暂不可用';
    img.parentNode.appendChild(fallback);
  },true);
  window.addEventListener('scroll',onScroll,{passive:true});
  window.setInterval(function(){
    if(state.tab===1&&state.view==='downloads'&&!state.tasksLoading)loadDownloads();
  },2200);
  content.addEventListener('click',onClick);
  content.addEventListener('change',onChange);
  content.addEventListener('keydown',onKeyDown);
  bottomNav.addEventListener('click',onClick);
  header.addEventListener('click',onClick);
  modalLayer.addEventListener('click',function(e){
    if(e.target===modalLayer)closeModal();
    else onClick(e);
  });

  function boot() {
    switchTab(0);
  }
  boot();
})();