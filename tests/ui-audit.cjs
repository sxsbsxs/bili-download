const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const { pathToFileURL } = require('url');

const ROOT = process.env.GITHUB_WORKSPACE || process.cwd();
const WEB = path.join(ROOT, 'app/src/main/assets/web');
const OUT = process.env.UI_AUDIT_OUTPUT || '/tmp/bilidl-ui-audit';
fs.mkdirSync(OUT, { recursive: true });

const svg = (a, b, label) => 'data:image/svg+xml;base64,' + Buffer.from(
  '<svg xmlns="http://www.w3.org/2000/svg" width="640" height="360"><defs><linearGradient id="g" x2="1" y2="1"><stop stop-color="' + a + '"/><stop offset="1" stop-color="' + b + '"/></linearGradient></defs><rect width="640" height="360" fill="url(#g)"/><circle cx="500" cy="95" r="110" fill="#fff" opacity=".13"/><path d="M0 290 Q180 180 330 300 T640 250 V360 H0Z" fill="#fff" opacity=".12"/><text x="30" y="280" font-size="42" font-weight="700" fill="#fff">' + label + '</text></svg>'
).toString('base64');
const covers = [
  svg('#304d78','#8c9ab8','BILIBILI'), svg('#a75e67','#e7b4a5','ANIMATION'),
  svg('#344d56','#89a59b','TECH'), svg('#7b5f42','#d9ad78','LIFE'),
  svg('#5a527f','#b4a1cf','GAME'), svg('#3c647d','#93c0d4','MUSIC'),
  svg('#6c4d50','#c68a88','MOVIE'), svg('#505f3d','#a6b883','FOOD')
];
const videos = Array.from({length:8}, (_,i) => ({
  title: [
    '这个季度最值得看的动画作品盘点，制作细节真的太惊艳了',
    '实测这款设备：日常使用体验与性能表现完整记录',
    '从入门到进阶，几个容易忽略的剪辑技巧分享',
    '周末城市漫游记录：发现一家很有意思的小店',
    '这段游戏实况太精彩了，最后的反转完全没想到',
    '一首适合循环播放的音乐，现场版本氛围感拉满',
    '经典电影镜头解析：构图和光影是怎么完成的',
    '十分钟学会这道家常菜，步骤简单而且很下饭'
  ][i],
  cover:'https://audit.invalid/cover-'+i+'.jpg',
  coverUrl:'https://audit.invalid/cover-'+i+'.jpg',
  author:['哔哩哔哩番剧','科技观察员','剪辑研究所','城市漫游计划','游戏日常','音乐现场','电影档案馆','厨房笔记'][i],
  play:['128.6万','36.2万','8.9万','15.4万','92.1万','6.8万','42.7万','21.3万'][i],
  duration:['12:36','08:42','16:09','05:31','21:08','04:56','13:27','09:18'][i],
  bvid:'BV1xx411c7mD', aid:100000+i,
  url:'https://www.bilibili.com/video/BV1xx411c7mD'
}));
const tasks = [
  {id:'task-1',title:'完整视频下载任务：测试多连接下载与实时速度展示',status:'downloading',progress:68,downloadedBytes:73400320,totalBytes:107374182,speed:5242880,quality:'1080P',uploader:'科技观察员',durationSeconds:642,detail:'正在下载视频分段',cover:videos[2].cover,saved:false},
  {id:'task-2',title:'已完成视频：动画季度新番导览',status:'completed',progress:100,downloadedBytes:125829120,totalBytes:125829120,outputBytes:125829120,speed:0,quality:'1080P',uploader:'哔哩哔哩番剧',durationSeconds:756,detail:'',cover:videos[0].cover,saved:true,size:'120 MB'},
  {id:'task-3',title:'失败任务示例：网络连接中断后的恢复提示',status:'failed',progress:42,downloadedBytes:44040192,totalBytes:104857600,speed:0,quality:'720P',uploader:'剪辑研究所',durationSeconds:969,detail:'HTTP 403：视频地址已失效，请重新解析后再试',cover:videos[1].cover,saved:false}
];
const account = {
  name:'示例哔哩用户',status:'B站账号已连接',loggedIn:true,mid:12345678,
  signature:'记录喜欢的视频与创作灵感。这里使用较长签名检查截断和展开状态。',
  followerCount:12800,followingCount:326,likeCount:98700,level:6,vip:true,
  vipLabel:'年度大会员',officialTitle:'个人认证',
  coverUrl:'https://audit.invalid/space-cover.jpg',avatarUrl:'https://audit.invalid/avatar.jpg'
};
const settings = {
  qualityIndex:1,concurrencyIndex:8,videoNameTemplate:'AV{AID}-{VideoName}-{Page}',
  audioNameTemplate:'AV{AID}-{VideoName}-音频-{Page}',mixedNameTemplate:'AV{AID}-{VideoName}-{Page}',
  downloadPath:'Download/BiliDl',downloadRetryCount:3,defaultDownloadCover:true,
  defaultDownloadDanmaku:true,defaultDownloadSubtitles:false,preferredVideoCodecIndex:0,
  mp4OutputExtension:'mp4',flvOutputExtension:'flv',autoRefreshExpiredUrls:true,
  autoCheckUpdate:true,wifiOnly:false
};
const spaceCards = videos.slice(0,6).map(v => ({
  title:v.title,subtitle:'播放 '+v.play+' · '+v.author,coverUrl:v.coverUrl,
  badge:v.duration,url:v.url
}));
const sections = [
  {key:'favorite',title:'收藏夹',total:12,cards:[
    {title:'动画收藏',subtitle:'36 个视频',badge:'公开',coverUrl:videos[0].coverUrl,url:'https://space.bilibili.com/123/favlist?fid=123456'},
    {title:'技术学习',subtitle:'18 个视频',badge:'公开',coverUrl:videos[2].coverUrl,url:'https://space.bilibili.com/123/favlist?fid=234567'}
  ]},
  {key:'bangumi',title:'追番',total:3,cards:[
    {title:'示例番剧：新番导览',subtitle:'更新至第 8 话',badge:'更新中',coverUrl:videos[0].coverUrl,url:'https://www.bilibili.com/bangumi/play/ss123456',poster:true}
  ]},
  {key:'coin',title:'最近投币',total:4,cards:spaceCards.slice(0,3)},
  {key:'like',title:'最近点赞',total:8,cards:spaceCards.slice(1,4)},
  {key:'video',title:'最近投稿',total:26,cards:spaceCards}
];
const comments = Array.from({length:24}, (_,i) => ({
  id:'comment-'+(i+1),userMid:1000+i,
  userName:['番剧爱好者','科技观察员','剪辑研究所','路过的观众'][i%4]+(i>3?i+1:''),
  avatarUrl:'https://audit.invalid/comment-'+i+'.jpg',
  message:['这个细节处理得很好，尤其是节奏和镜头衔接。','收藏了，后面准备按这个方法再试一次。','前面提到的设置项我也遇到过，确实有帮助。','画面质量不错，希望后续还能继续更新。'][i%4],
  timeText:(i+1)+'小时前',location:'江苏',floor:i+1,likeCount:128-i*3,
  replyCount:i%5,isPinned:i===0,isUploader:i===2,likedByMe:i===3
}));

function initBridge({videos,tasks,account,settings,sections,spaceCards}) {
  const isSpace = location.pathname.endsWith('/index.html');
  const params = new URLSearchParams(location.search);
  const currentAccount = params.get('auditLoggedOut') === '1'
    ? {name:'未登录',status:'尚未连接 B站账号',loggedIn:false,mid:0}
    : account;
  function send(id, action, data, error) {
    const delay = params.get('auditDelay') === '1' ? 750 : 12;
    setTimeout(() => {
      if (error) {
        if (typeof window.BiliHtmlError === 'function') window.BiliHtmlError(id,error);
        if (typeof window.BiliAppError === 'function') window.BiliAppError(id,error);
      } else {
        const encoded = JSON.stringify(data || {});
        if (typeof window.BiliHtmlReceive === 'function') window.BiliHtmlReceive(id,encoded);
        if (typeof window.BiliAppReceive === 'function') window.BiliAppReceive(id,encoded);
      }
    },delay);
  }
  window.BiliHost = {
    setSearchExpanded(){},
    request(id,action,raw) {
      let args={};
      try { args=raw?JSON.parse(raw):{}; } catch (_) {}
      const errorMode=params.get('auditError');
      const emptyMode=params.get('auditEmpty');
      if (errorMode===action) { send(id,action,null,'测试环境模拟：'+action+' 请求失败'); return; }
      let data={};
      if (action==='home') {
        data=isSpace?{mid:currentAccount.mid||account.mid,sections}:{videos:emptyMode==='home'?[]:videos,page:1,hasMore:true};
        if (isSpace&&emptyMode==='home') data={mid:currentAccount.mid||account.mid,sections:[]};
      } else if (action==='search') data={videos:emptyMode==='search'?[]:videos,page:1,hasMore:true};
      else if (action==='downloads') data={tasks};
      else if (action==='account') data=isSpace?currentAccount:{account:currentAccount,settings};
      else if (action==='search_history') data={items:['动画推荐','视频剪辑技巧','BV1xx411c7mD']};
      else if (action==='section') {
        const item=sections.find(x=>x.key===args.key);
        data={cards:item?item.cards:spaceCards};
      } else if (action==='folder') data={cards:spaceCards.slice(0,4)};
      else if (['save_search_history','clear_search_history','setting','task_action',
        'tab_selected','clear_cache','clear_completed','retry_failed'].includes(action)) data={ok:true};
      send(id,action,data);
    }
  };
}

async function newPage(browser,name) {
  const context=await browser.newContext({
    viewport:{width:393,height:852},deviceScaleFactor:2,isMobile:true,hasTouch:true,
    colorScheme:'light',reducedMotion:'reduce'
  });
  await context.route('https://audit.invalid/**',route=>route.fulfill({
    status:200,contentType:'image/svg+xml',
    body:'<svg xmlns="http://www.w3.org/2000/svg" width="640" height="360"><rect width="640" height="360" fill="#9aa8b7"/></svg>'
  }));
  await context.addInitScript(initBridge,{videos,tasks,account,settings,sections,spaceCards});
  const page=await context.newPage();
  page.setDefaultTimeout(15000);
  const errors=[];
  page.on('pageerror',e=>errors.push(String(e&&e.message||e)));
  page.on('console',m=>{if(m.type()==='error')errors.push('console: '+m.text());});
  page.__auditErrors=errors;page.__auditName=name;
  return {context,page};
}
const captures=[];
async function shot(page,name,selector,fullPage) {
  if(selector) await page.waitForSelector(selector);
  await page.waitForTimeout(100);
  const metrics=await page.evaluate(()=>{
    const d=document.documentElement,b=document.body;
    return {viewportWidth:d.clientWidth,documentWidth:d.scrollWidth,
      bodyWidth:b?b.scrollWidth:null,pageHeight:d.scrollHeight,
      dialogCount:document.querySelectorAll('.modal-card:not([hidden]),.modal:not([hidden]),[role="dialog"]:not([hidden])').length};
  });
  const file=path.join(OUT,name+'.png');
  let navDisplay=null;
  if(fullPage){
    navDisplay=await page.evaluate(()=>{
      const nav=document.getElementById('bottomNav');
      if(!nav)return null;
      const previous=nav.style.display;
      nav.style.display='none';
      return previous;
    });
  }
  await page.screenshot({path:file,fullPage:!!fullPage,animations:'disabled'});
  if(fullPage && navDisplay!==null){
    await page.evaluate(previous=>{
      const nav=document.getElementById('bottomNav');
      if(nav)nav.style.display=previous;
    },navDisplay);
  }
  captures.push({name,file:path.basename(file),page:page.__auditName,fullPage:!!fullPage,
    ...metrics,errors:page.__auditErrors.slice()});
}
async function paint(page,selectors) {
  await page.evaluate(({selectors})=>{
    const palettes=[
      ['#304d78','#8c9ab8'],['#a75e67','#e7b4a5'],['#344d56','#89a59b'],
      ['#7b5f42','#d9ad78'],['#5a527f','#b4a1cf'],['#3c647d','#93c0d4'],
      ['#6c4d50','#c68a88'],['#505f3d','#a6b883']
    ];
    let index=0;
    selectors.forEach(selector=>document.querySelectorAll(selector).forEach(node=>{
      const pair=palettes[index++%palettes.length];
      const label='BILIDL '+index;
      const svg='<svg xmlns="http://www.w3.org/2000/svg" width="640" height="360"><defs><linearGradient id="g" x2="1" y2="1"><stop stop-color="'+pair[0]+'"/><stop offset="1" stop-color="'+pair[1]+'"/></linearGradient></defs><rect width="640" height="360" fill="url(#g)"/><circle cx="500" cy="95" r="110" fill="#fff" opacity=".13"/><path d="M0 290 Q180 180 330 300 T640 250 V360 H0Z" fill="#fff" opacity=".12"/><text x="30" y="280" font-size="42" font-weight="700" fill="#fff">'+label+'</text></svg>';
      const source='data:image/svg+xml;charset=utf-8,'+encodeURIComponent(svg);
      if(node.tagName==='IMG'){
        node.removeAttribute('onerror');
        node.removeAttribute('srcset');
        node.src=source;
        node.style.objectFit='cover';
        return;
      }
      node.style.backgroundImage='url("'+source+'")';
      node.style.backgroundSize='cover';
      node.style.backgroundPosition='center';
      node.querySelectorAll('.video-cover-placeholder,.task-cover-placeholder,.image-fallback,.image-missing').forEach(child=>child.remove());
      const old=node.querySelector('img');
      if(old){
        old.removeAttribute('onerror');
        old.removeAttribute('srcset');
        old.style.opacity='0';
        old.style.position='absolute';
        old.style.inset='0';
        old.style.width='100%';
        old.style.height='100%';
        old.style.pointerEvents='none';
      }
    }));
  },{selectors});
}
async function auditAppShell(browser) {
  const file=pathToFileURL(path.join(WEB,'app.html')).href;
  const a=await newPage(browser,'app.html: main shell');
  const page=a.page;
  await page.goto(file,{waitUntil:'load'});
  await page.waitForSelector('.video-grid-card');
  await paint(page,['.video-grid-cover']);
  await shot(page,'01-home-main-viewport','.home-screen',false);
  await shot(page,'02-home-main-full','.home-screen',true);
  const channel=page.locator('[data-channel]').nth(1);
  if(await channel.count()){await channel.click();await shot(page,'03-home-channel-selected','.home-screen',false);}
  await page.locator('[data-open-search]').click();
  await page.waitForSelector('.search-history-items');
  await shot(page,'04-search-history','#historyArea',false);
  await page.locator('#searchInput').fill('动画推荐');
  await page.locator('#searchForm button[type="submit"]').click();
  await page.waitForSelector('.search-feed .video-row');
  await paint(page,['.video-cover']);
  await shot(page,'05-search-results','.search-screen',true);
  const category=page.locator('[data-category]').nth(1);
  if(await category.count()) await category.click();
  const order=page.locator('[data-order="pubdate"]');
  if(await order.count()) await order.click();
  await page.waitForSelector('.search-feed .video-row');
  await shot(page,'06-search-filter-and-sort','.search-screen',false);
  await page.locator('[data-close-search]').click();
  await page.locator('[data-tab="1"]').click();
  await page.waitForSelector('.task-card');
  await paint(page,['.task-cover']);
  await shot(page,'07-downloads-all','.downloads-screen',true);
  const failedFilter=page.locator('[data-download-filter="failed"]');
  if(await failedFilter.count()){await failedFilter.click();await shot(page,'08-downloads-failed-filter','.downloads-screen',true);}
  await page.locator('[data-download-filter="all"]').click();
  const completed=page.locator('.task-card[data-task-status="completed"]').first();
  await completed.locator('[data-task-menu-toggle]').click();
  await completed.locator('[data-confirm-delete]').click();
  await shot(page,'09-download-delete-choice-modal','#modalLayer:not([hidden])',false);
  await page.locator('[data-modal-close]').click();
  const failed=page.locator('.task-card[data-task-status="failed"]').first();
  await failed.locator('[data-task-menu-toggle]').click();
  await failed.locator('[data-task-action="details"]').click();
  await shot(page,'10-download-task-details-modal','#modalLayer:not([hidden])',false);
  await page.locator('[data-modal-close]').click();
  const clearDone=page.locator('[data-action="clear-completed"]');
  if(await clearDone.count()){
    await clearDone.click();await shot(page,'11-download-clear-completed-modal','#modalLayer:not([hidden])',false);
    await page.locator('[data-modal-close]').click();
  }
  await page.locator('[data-tab="2"]').click();
  await page.waitForSelector('.profile-overview');
  await shot(page,'12-profile-overview','.profile-screen',false);
  await page.locator('.settings-disclosure').evaluateAll(nodes=>nodes.forEach(n=>{n.open=true;}));
  await shot(page,'13-profile-all-settings','.profile-screen',true);
  const clearCache=page.locator('[data-action="clear-cache"]');
  if(await clearCache.count()){
    await clearCache.click();await shot(page,'14-profile-clear-cache-modal','#modalLayer:not([hidden])',false);
    await page.locator('[data-modal-close]').click();
  }
  await a.context.close();

  const error=await newPage(browser,'app.html: home error');
  await error.page.goto(file+'?auditError=home',{waitUntil:'load'});
  await error.page.waitForSelector('.error-panel');
  await shot(error.page,'15-home-error-state','.home-screen',false);
  await error.context.close();

  const empty=await newPage(browser,'app.html: search empty');
  await empty.page.goto(file+'?auditEmpty=search',{waitUntil:'load'});
  await empty.page.waitForSelector('.video-grid-card');
  await empty.page.locator('[data-open-search]').click();
  await empty.page.locator('#searchInput').fill('没有结果的关键词');
  await empty.page.locator('#searchForm button[type="submit"]').click();
  await empty.page.waitForSelector('.empty-state');
  await shot(empty.page,'16-search-empty-state','.search-screen',false);
  await empty.context.close();

  const loggedOut=await newPage(browser,'app.html: logged out');
  await loggedOut.page.goto(file+'?auditLoggedOut=1',{waitUntil:'load'});
  await loggedOut.page.locator('[data-tab="2"]').click();
  await loggedOut.page.waitForSelector('.profile-overview');
  await shot(loggedOut.page,'17-profile-logged-out','.profile-screen',false);
  await loggedOut.context.close();
}

async function auditPersonalSpace(browser) {
  const file=pathToFileURL(path.join(WEB,'index.html')).href;
  const a=await newPage(browser,'index.html: personal space');
  const page=a.page;
  await page.goto(file,{waitUntil:'load'});
  await page.waitForSelector('.profile');
  await paint(page,['.profile-banner','.profile-avatar','.content-image']);
  await shot(page,'18-personal-space-home','#content',true);
  await page.locator('.space-tab[data-tab="publish"]').click();
  await page.waitForSelector('.tab-content');
  await paint(page,['.content-image']);
  await shot(page,'19-personal-space-publish','#content',true);
  await page.locator('.space-tab[data-tab="favorite"]').click();
  await page.waitForSelector('.tab-content');
  await paint(page,['.content-image']);
  await shot(page,'20-personal-space-favorites','#content',true);
  // The shortcut strip exists only on the home tab, not inside publish/favorites.
  await page.locator('.space-tab[data-tab="home"]').click();
  await page.waitForSelector('.shortcut-strip .shortcut[data-more="video"]');
  await shot(page,'21-personal-space-home-shortcuts','#content',false);
  await page.locator('.shortcut[data-more="video"]').click();
  await page.waitForSelector('.detail-content');
  await paint(page,['.content-image']);
  await shot(page,'21-personal-space-section','#content',true);
  await page.locator('[data-back]').click();
  await page.locator('.space-tab[data-tab="favorite"]').click();
  await page.waitForSelector('.folder-grid');
  await page.locator('.folder-item[data-ref]').first().click();
  await page.waitForSelector('.detail-content');
  await paint(page,['.content-image']);
  await shot(page,'22-personal-space-folder','#content',true);
  await a.context.close();

  const error=await newPage(browser,'index.html: section error');
  await error.page.goto(file+'?auditError=section',{waitUntil:'load'});
  await error.page.waitForSelector('.profile');
  await error.page.locator('.shortcut[data-more="video"]').click();
  await error.page.waitForSelector('.detail-content .error-state');
  await shot(error.page,'23-personal-space-error','#content',true);
  await error.context.close();
}

async function auditLogin(browser) {
  const file=pathToFileURL(path.join(WEB,'login.html')).href;
  const a=await newPage(browser,'login.html: QR login');
  const page=a.page;
  await page.goto(file,{waitUntil:'load'});
  await page.evaluate(()=>window.BiliLogin.update({loading:true,status:'正在获取二维码…',overlayText:'正在连接 B 站登录服务…'}));
  await shot(page,'24-login-loading','main',false);
  const qr='data:image/svg+xml;base64,'+Buffer.from('<svg xmlns="http://www.w3.org/2000/svg" width="260" height="260"><rect width="260" height="260" fill="white"/><g fill="#111"><path d="M12 12h72v72H12zM176 12h72v72h-72zM12 176h72v72H12z"/><path d="M24 24h48v48H24zM188 24h48v48h-48zM24 188h48v48H24z" fill="white"/><path d="M34 34h28v28H34zM198 34h28v28h-28zM34 198h28v28H34zM104 12h16v16h-16zM136 44h16v16h-16zM96 92h20v20H96zM140 104h12v12h-12zM100 144h16v16h-16zM132 176h16v16h-16zM176 128h20v20h-20zM220 112h20v20h-20zM120 220h18v18h-18zM164 204h18v18h-18z"/></g></svg>').toString('base64');
  await page.evaluate(q=>window.BiliLogin.update({qrData:q,status:'等待扫码…'}),qr);
  await shot(page,'25-login-qr-ready','main',false);
  await page.evaluate(()=>window.BiliLogin.update({expired:true,status:'二维码已过期，请刷新',overlayText:'二维码已过期'}));
  await shot(page,'26-login-expired','main',false);
  await page.evaluate(()=>window.BiliLogin.update({error:true,status:'连接登录服务失败',overlayText:'网络连接失败，请重试'}));
  await shot(page,'27-login-error','main',false);
  await a.context.close();
}

async function auditUserSpace(browser) {
  const file=pathToFileURL(path.join(WEB,'user-space.html')).href;
  const a=await newPage(browser,'user-space.html: UP profile');
  const page=a.page;
  await page.goto(file,{waitUntil:'load'});
  await page.evaluate(({videos,account})=>{
    window.BiliUserSpace.update({
      profile:{name:account.name,mid:account.mid,signature:account.signature,
        level:account.level,vipLabel:account.vipLabel,officialTitle:account.officialTitle,
        followerCount:account.followerCount,followingCount:account.followingCount,
        likeCount:account.likeCount,coverUrl:'https://audit.invalid/user-cover.jpg',
        avatarUrl:'https://audit.invalid/user-avatar.jpg'},
      videos:videos.map((v,i)=>({index:i,title:v.title,cover:v.coverUrl,duration:v.duration,
        play:v.play,danmaku:'1.2万',publishTimeText:'2026-12-'+String(18-i).padStart(2,'0')})),
      status:'已加载 8 个投稿',hasMore:true,loggedIn:true
    });
  },{videos,account});
  await paint(page,['.cover','.avatar','.thumb']);
  await shot(page,'28-up-space-profile-and-videos','#space',true);
  await page.evaluate(()=>window.BiliUserSpace.update({profile:null,videos:[],
    status:'该 UP 主暂时没有公开投稿',loading:false,hasMore:false,loggedIn:false}));
  await shot(page,'29-up-space-empty','#space',false);
  await page.evaluate(()=>window.BiliUserSpace.update({profile:null,videos:[],
    status:'读取用户资料失败，请检查网络',statusError:true,loading:false,hasMore:false}));
  await shot(page,'30-up-space-error','#space',false);
  await page.evaluate(()=>window.BiliUserSpace.update({profile:null,videos:[],
    status:'正在加载用户资料…',statusError:false,loading:true,hasMore:true}));
  await shot(page,'31-up-space-loading','#space',false);
  await a.context.close();
}

async function auditVideoDetail(browser) {
  const file=pathToFileURL(path.join(WEB,'video-detail.html')).href;
  const a=await newPage(browser,'video-detail.html: detail/player/comments');
  const page=a.page;
  await page.goto(file,{waitUntil:'load'});
  const detail={
    title:videos[0].title,uploader:'哔哩哔哩番剧',ownerMid:123456,
    ownerAvatarUrl:'https://audit.invalid/uploader.jpg',
    viewCount:1286000,danmakuCount:24600,likeCount:98600,coinCount:12600,
    favoriteCount:35800,commentCount:1865,bvid:'BV1xx411c7mD',
    categoryName:'动画',publishDate:'2026-12-18',
    tags:['动画','新番','制作','剧情','剪辑'],
    description:'这是用于检查视频详情长文本布局的测试简介。'.repeat(18),
    qualityLabel:'1080P 高清',speedLabel:'1.0x',
    pages:[{pageNumber:1,part:'第一部分：开场与制作介绍'},
      {pageNumber:2,part:'第二部分：人物设定与分镜'},
      {pageNumber:3,part:'第三部分：后期与成片效果'}],
    page:1,danmakuVisible:true,loggedIn:true,userLiked:true,userFavorited:false,
    comments,commentsSort:'按热度',commentsHasMore:true,commentsStatus:'已加载 24 条评论',
    related:videos.slice(1,7).map((v,i)=>({aid:v.aid,bvid:v.bvid,title:v.title,
      author:v.author,viewCount:36200+i*10000,coverUrl:v.coverUrl,duration:v.duration})),
    relatedStatus:'相关推荐已加载'
  };
  await page.evaluate(data=>window.BiliDetail.update(data),detail);
  await paint(page,['.avatar','.comment-avatar','.related-cover']);
  await shot(page,'32-video-detail-overview','#detailContent',false);
  await page.locator('[data-action="expand-description"]').click();
  await shot(page,'33-video-detail-description-expanded','#detailContent',false);
  await page.locator('[data-detail-tab="comments"]').click();
  await page.locator('#detail-comments').scrollIntoViewIfNeeded();
  await shot(page,'34-video-detail-comments','#detail-comments',false);
  await shot(page,'35-video-detail-comments-full','#detail-comments',true);
  await page.locator('[data-detail-tab="related"]').click();
  await page.locator('#detail-related').scrollIntoViewIfNeeded();
  await paint(page,['.related-cover']);
  await shot(page,'36-video-detail-related','#detail-related',true);
  await page.locator('.detail-options summary').click();
  await page.locator('[data-action="parts"]').click();
  await shot(page,'37-video-detail-part-selection-modal','#detailModal:not([hidden])',false);
  await page.locator('[data-close-modal]').click();
  await a.context.close();
}

async function main() {
  const browser=await chromium.launch({headless:true,args:['--no-sandbox','--allow-file-access-from-files']});
  const suiteFailures=[];
  async function runSuite(name,fn) {
    try { await fn(browser); console.log('AUDIT_SUITE_OK '+name); }
    catch(error) {
      const message=String(error&&error.stack||error);
      suiteFailures.push({name,error:message});
      console.error('AUDIT_SUITE_FAILED '+name+'\\n'+message);
    }
  }
  try {
    await runSuite('main-shell',auditAppShell);
    await runSuite('personal-space',auditPersonalSpace);
    await runSuite('qr-login',auditLogin);
    await runSuite('up-user-space',auditUserSpace);
    await runSuite('video-detail',auditVideoDetail);
  } finally { await browser.close(); }
  const report={
    generatedAt:new Date().toISOString(),
    viewport:{width:393,height:852,deviceScaleFactor:2},
    htmlFilesAudited:['app.html','index.html','login.html','user-space.html','video-detail.html'],
    mainShellViews:['home','search','downloads','profile'],
    screenshotCount:captures.length,
    suiteFailures,
    screenshots:captures
  };
  fs.writeFileSync(path.join(OUT,'coverage.json'),JSON.stringify(report,null,2));
  fs.writeFileSync(path.join(OUT,'coverage.md'),
    '# BiliDl HTML UI audit\n\n'+
    '- HTML files rendered: '+report.htmlFilesAudited.length+'\n'+
    '- Screens and interactive states captured: '+captures.length+'\n'+
    '- Device viewport: 393 × 852 CSS px, DPR 2\n\n'+
    '## Captures\n\n'+captures.map(x=>'- '+x.file+' — '+x.page+'; width '+x.documentWidth+'/'+x.viewportWidth+' px; height '+x.pageHeight+' px').join('\n')+
    '\n\n## Separate native audit boundary\n\n'+
    'This Playwright report does not count Android-native Activity chrome, Media3 PlayerView surfaces, native AlertDialogs/BottomSheets, or Android system share/document pickers. These require an Android emulator or physical-device pass.\n'
  );
  const errors=captures.filter(x=>x.errors.length);
  console.log(JSON.stringify({screenshotCount:captures.length,errors:errors.length,output:OUT},null,2));
  if(errors.length||suiteFailures.length){
    console.error(JSON.stringify({suiteFailures:suiteFailures.map(x=>x.name),pageErrors:errors.map(x=>x.name)}));
    process.exitCode=1;
  }
}
main().catch(e=>{console.error(e&&e.stack||e);process.exit(1);});
