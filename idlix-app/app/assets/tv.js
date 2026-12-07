/* IDLIX TV 2.0 — page-side shell.
 *
 * Loaded after the site's own scripts. It never replaces the site router; it
 * only cleans the page, adds the TV shell (continue watching, subtitles, idle
 * screen, ad shield) and bridges watch progress to the Android side.
 */
(function () {
  'use strict';

  if (window.__IDLIX_TV__) {
    try { window.IdlixTV && window.IdlixTV.refresh(); } catch (e) {}
    return;
  }
  window.__IDLIX_TV__ = 1;

  var VERSION = '2.0.0';
  var WATCH_HIDE = 'idlix-watch-hidden';
  var HOME_MIRROR = window.__IDLIX_TV_MIRROR__ || location.origin;

  var N = (window.IdlixNative && typeof window.IdlixNative.getHistory === 'function')
    ? window.IdlixNative
    : null;

  function log(msg) {
    try { N && N.log(String(msg)); } catch (e) {}
  }

  function $(sel, root) { return (root || document).querySelector(sel); }
  function $$(sel, root) { return Array.prototype.slice.call((root || document).querySelectorAll(sel)); }
  function on(el, ev, fn, opt) { if (el) el.addEventListener(ev, fn, opt || false); }
  function clamp(v, a, b) { return Math.max(a, Math.min(b, v)); }
  function now() { return Date.now(); }

  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }

  function decodeEntities(s) {
    var t = document.createElement('textarea');
    t.innerHTML = String(s || '');
    return t.value;
  }

  function fmt(sec) {
    sec = Math.max(0, Math.round(Number(sec) || 0));
    var h = Math.floor(sec / 3600);
    var m = Math.floor((sec % 3600) / 60);
    var s = sec % 60;
    return (h > 0 ? h + ':' + (m < 10 ? '0' : '') : '') + m + ':' + (s < 10 ? '0' : '') + s;
  }

  function absolute(url) {
    try { return new URL(url, location.href).href; } catch (e) { return url || ''; }
  }

  function sameSite(url) {
    try {
      var h = new URL(url, location.href).hostname.toLowerCase();
      return h === 'idlix.com' || /\.idlix\.com$/.test(h)
        || h === 'idlixian.com' || /\.idlixian\.com$/.test(h)
        || h === 'idlixku.com' || /\.idlixku\.com$/.test(h);
    } catch (e) { return false; }
  }

  function isMirror(url) {
    return sameSite(url);
  }

  // ---------------------------------------------------------------- state

  var S = {
    video: null,
    saveAt: 0,
    lastHref: location.href,
    route: '',
    content: null,
    history: [],
    historySig: '',
    watch: false,
    readyAt: 0,
    watchHidden: [],
    playerActiveAt: 0,
    resumeDoneFor: '',
    resumeApplied: null,
    idleTimer: 0,
    idleVisible: false,
    idleBgTimer: 0,
    idleClockTimer: 0,
    idleBgs: [],
    idleBgIndex: 0,
    adShield: null,
    adTimer: 0,
    adShownAt: 0,
    toastTimer: 0,
    cc: {
      video: null,
      cues: [],
      enabled: true,
      offset: 0,
      contentId: '',
      urls: {},
      loading: {},
      raf: 0,
      token: 0,
      useFrame: true,
      lastText: ''
    },
    next: null,
    nextTimer: 0,
    nextUrl: '',
    controlsUntil: 0,
    playerTitle: null,
    prevFocus: null,
    autoUnmute: false
  };

  // ---------------------------------------------------------------- bridge

  function historyRaw() {
    try { return N ? String(N.getHistory() || '[]') : '[]'; } catch (e) { return '[]'; }
  }

  function historyList() {
    try {
      var list = JSON.parse(historyRaw());
      return Array.isArray(list) ? list : [];
    } catch (e) { return []; }
  }

  function saveProgress(force) {
    if (!N || !S.video || !S.content) return;
    var v = S.video;
    if (!v.duration || !isFinite(v.duration) || v.duration < 60) return;
    if (isAdVideo(v)) return;
    var t = now();
    if (!force && t - S.saveAt < 5000) return;
    S.saveAt = t;
    var info = pageInfo();
    if (!info) return;
    var rec = {
      id: S.content.id,
      kind: S.content.kind,
      title: info.title,
      seriesId: S.content.seriesId || '',
      seriesTitle: info.seriesTitle || '',
      season: S.content.season || 0,
      episode: S.content.episode || 0,
      poster: info.poster,
      backdrop: info.backdrop,
      path: location.pathname,
      pos: v.currentTime,
      dur: v.duration,
      updatedAt: t
    };
    try { N.saveProgress(JSON.stringify(rec)); } catch (e) {}
  }

  function saveNow() {
    saveProgress(true);
  }

  // ---------------------------------------------------------------- page info

  function routeKind() {
    var p = location.pathname;
    if (/^\/movie\/[^/]+\/?$/.test(p)) return 'movie';
    if (/^\/series\/[^/]+\/season\/\d+\/episode\/\d+\/?$/.test(p)) return 'episode';
    if (/^\/series\/[^/]+\/?$/.test(p)) return 'series';
    if (p === '/' || p === '') return 'home';
    if (p.indexOf('/movie') === 0) return 'movies';
    if (p.indexOf('/series') === 0) return 'series-list';
    return 'other';
  }

  function contentInfo() {
    var p = location.pathname;
    var m = p.match(/^\/movie\/([^/]+)\/?$/);
    if (m) {
      return { id: 'movie/' + m[1], kind: 'movie', slug: m[1] };
    }
    m = p.match(/^\/series\/([^/]+)\/season\/(\d+)\/episode\/(\d+)\/?$/);
    if (m) {
      return {
        id: 'series/' + m[1] + '/s' + m[2] + 'e' + m[3],
        kind: 'episode',
        slug: m[1],
        seriesId: 'series/' + m[1],
        season: parseInt(m[2], 10),
        episode: parseInt(m[3], 10)
      };
    }
    return null;
  }

  function cleanTitle() {
    var t = document.title || '';
    t = t.replace(/\s*[-|]\s*IDLIX.*$/i, '').replace(/\s*\/\s*IDLIX.*$/i, '');
    t = t.replace(/^Nonton(\s+Serial)?\s+/i, '').trim();
    return t;
  }

  function pageInfo() {
    var title = cleanTitle() || (document.querySelector('h1') ? document.querySelector('h1').textContent.trim() : '');
    var og = document.querySelector('meta[property="og:image"]');
    var ogUrl = og && og.content ? absolute(og.content) : '';

    // The og:image is a branded promo card. Prefer a clean TMDB backdrop from
    // the page hero for the continue card and the idle screen.
    var backdrop = '';
    var bestW = 0;
    $$('.featured-hero img, .hero-billboard img, [class*="hero"] img, main img').forEach(function (img) {
      var src = img.currentSrc || img.src || '';
      if (!src || !/(image\.tmdb\.org|\/og\/)/.test(src)) return;
      if (/w185|w300|w342|w500\//.test(src)) return;
      var r = img.getBoundingClientRect();
      var w = r.width || img.naturalWidth || 0;
      if (w > bestW) { bestW = w; backdrop = src; }
    });
    if (!backdrop) backdrop = ogUrl;
    if (!backdrop) {
      var hero = document.querySelector('.featured-hero img, .content-hero img, main img');
      backdrop = hero ? (hero.currentSrc || hero.src || '') : '';
    }
    var seriesTitle = '';
    if (S.content && S.content.kind === 'episode') {
      seriesTitle = title.replace(/\s+Season\s+\d+.*$/i, '').replace(/\s+S\d+\s*E\d+.*$/i, '').trim();
      if (!seriesTitle) seriesTitle = title;
    }
    return { title: title, seriesTitle: seriesTitle, poster: backdrop || ogUrl, backdrop: backdrop || ogUrl };
  }

  // ---------------------------------------------------------------- ads

  function isAdVideo(v) {
    var s = v && (v.currentSrc || v.src || '');
    if (!s) return false;
    if (/^blob:/.test(s)) {
      try { return new URL(s).origin !== location.origin; } catch (e) { return false; }
    }
    if (/^https?:/i.test(s)) {
      try { return new URL(s, location.href).origin !== location.origin; } catch (e) { return true; }
    }
    return false;
  }

  function lookLikeAdNode(el) {
    if (!el) return false;
    var c = String(el.className || '') + ' ' + String(el.id || '');
    return /(^|[\s_-])(ad|ads|advert|sponsor|popunder|preroll|pre-roll)([\s_-]|$)/i.test(c);
  }

  function adSignals() {
    var skip = $('.shaka-skip-ad-button');
    if (skip && !skip.disabled && !skip.classList.contains('shaka-hidden')) return true;
    var adControls = $('.shaka-ad-controls');
    if (adControls && !adControls.classList.contains('shaka-hidden')) return true;
    var counter = $('.shaka-skip-ad-counter');
    if (counter && !counter.classList.contains('shaka-hidden') && counter.textContent.trim()) return true;
    var vids = $$('video');
    for (var i = 0; i < vids.length; i++) {
      if (isAdVideo(vids[i]) && !vids[i].paused) return true;
    }
    var candidates = $$('[class*="ad-overlay"],[class*="ad-countdown"],[class*="skip-ad"],[id*="ad-overlay"],[id*="ad-countdown"]');
    for (var j = 0; j < candidates.length; j++) {
      var r = candidates[j].getBoundingClientRect();
      if (r.width > 40 && r.height > 40 && getComputedStyle(candidates[j]).display !== 'none') return true;
    }
    return false;
  }

  function skipAds() {
    $$('video').forEach(function (v) {
      if (!isAdVideo(v)) return;
      try { v.muted = true; } catch (e) {}
      try {
        if (v.duration && isFinite(v.duration) && v.duration > 0 && v.currentTime < v.duration - 0.4) {
          v.currentTime = Math.max(0, v.duration - 0.15);
        }
      } catch (e) {}
    });
    var skip = $('.shaka-skip-ad-button');
    if (skip && !skip.disabled) {
      try { skip.click(); } catch (e) {}
    }
  }

  function ensureAdShield() {
    if (S.adShield && S.adShield.isConnected) return S.adShield;
    var el = document.createElement('div');
    el.id = 'idlix-adshield';
    el.innerHTML = '<div class="idlix-adshield__brand">IDLIX</div>' +
      '<div class="idlix-adshield__ring"></div>' +
      '<div class="idlix-adshield__text">Menyiapkan tayangan…</div>';
    document.body.appendChild(el);
    S.adShield = el;
    return el;
  }

  function updateAdShield() {
    var shield = ensureAdShield();
    var player = $('.hero-player-playing');
    if (!S.watch && !player) {
      shield.classList.remove('is-on');
      S.adShownAt = 0;
      return;
    }
    var main = mainVideo();
    var ad = adSignals();
    var loading = !main && !ad;
    if (ad) {
      if (!S.watch) setWatch(true);
      if (!shield.classList.contains('is-on')) {
        shield.classList.add('is-on');
        S.adShownAt = now();
      }
      skipAds();
      return;
    }
    if (loading) {
      if (!S.adShownAt) S.adShownAt = now();
      if (now() - S.adShownAt > 700) shield.classList.add('is-on');
      return;
    }
    shield.classList.remove('is-on');
    S.adShownAt = 0;
  }

  function cleanAds() {
    $$('.nb-sponsor-pair, .wc-sponsor, [class*="sponsor" i], [id*="sponsor" i]').forEach(function (el) {
      el.style.display = 'none';
    });
    $$('a[href*="bit.ly"],a[href*="cutt.ly"],a[href*="IDLIX288"],a[href*="IDLIX188"],a[href*="qq288"]').forEach(function (a) {
      var box = a.closest('.nb-sponsor-pair') || a.closest('.my-3') || a.closest('.my-4') || a.closest('section');
      if (box) box.style.display = 'none';
    });
    $$('img[src*="qq288"],img[src*="blogger.googleusercontent"]').forEach(function (img) {
      var box = img.closest('.nb-sponsor-pair') || img.closest('.my-3') || img.closest('.my-4');
      if (box) box.style.display = 'none';
      else img.style.display = 'none';
    });
    $$('a[href*="/watch-party"],a[href*="4play.my.id"],a[href*="t.me/"],a[href*="discord.gg"]').forEach(function (a) {
      a.style.display = 'none';
    });
    $$('.content-action-btn, .header-nav-secondary, .header-nav-link, .mobile-nav-link').forEach(function (el) {
      var t = (el.textContent || '').trim().toLowerCase();
      if (t.indexOf('nonton bareng') >= 0 || t.indexOf('bagikan') === 0) {
        el.style.display = 'none';
      }
    });
    if (routeKind() === 'home') {
      [].slice.call(document.querySelectorAll('section.section-card, section')).forEach(function (sec) {
        if (sec.getAttribute('data-idlix-continue') === '1') return;
        var txt = (sec.textContent || '').toLowerCase();
        if (txt.indexOf('biar besok tinggal lanjut') >= 0) sec.style.display = 'none';
        if (txt.indexOf('akun gratis') >= 0 && txt.indexOf('nonton') >= 0 && sec.querySelector('button')) {
          sec.style.display = 'none';
        }
      });
      // The guest/account and awards promos sit between the billboard and the
      // first row; on a TV they are just dead space.
      [].slice.call(document.querySelectorAll('main .page-container')).forEach(function (pc) {
        var t = (pc.textContent || '').toLowerCase();
        if (t.indexOf('biar besok tinggal lanjut') >= 0 ||
            t.indexOf('penghargaan 2026') >= 0 ||
            t.indexOf('voting sudah dibuka') >= 0 ||
            (t.indexOf('akun gratis kamu') >= 0 && t.indexOf('simpan favoritmu') >= 0)) {
          pc.style.display = 'none';
        }
      });
    }
  }

  function blockPopups() {
    try {
      window.open = function (u) {
        log('blocked window.open ' + u);
        return null;
      };
    } catch (e) {}
    on(document, 'click', function (e) {
      var a = e.target && e.target.closest ? e.target.closest('a[href]') : null;
      if (!a) return;
      var href = a.getAttribute('href') || '';
      if (!href || href.charAt(0) === '#') return;
      var abs;
      try { abs = new URL(href, location.href); } catch (err) { return; }
      if (abs.protocol !== 'https:' && abs.protocol !== 'http:') return;
      if (sameSite(abs.href) || abs.hostname === 'e2e.majorplay.net') {
        if (!sameSite(abs.href)) return;
        if (abs.origin === location.origin) return;
        e.preventDefault();
        e.stopPropagation();
        location.assign(HOME_MIRROR + abs.pathname + abs.search);
        return;
      }
      e.preventDefault();
      e.stopPropagation();
      log('blocked external link ' + href);
      toast('Link eksternal diblokir');
    }, true);
  }

  // ---------------------------------------------------------------- video

  function mainVideo() {
    var best = null;
    var vids = $$('video');
    for (var i = 0; i < vids.length; i++) {
      var v = vids[i];
      if (!v.duration || !isFinite(v.duration) || v.duration < 60) continue;
      if (isAdVideo(v)) continue;
      best = v;
      if (!v.paused) return v;
    }
    return best;
  }

  function bindVideos() {
    $$('video').forEach(function (v) {
      if (v.__idlixBound) return;
      v.__idlixBound = 1;
      on(v, 'play', function () {
        if (isAdVideo(v)) {
          setWatch(true);
          updateAdShield();
          skipAds();
          return;
        }
        setWatch(true);
        setVideo(v);
        saveProgress(true);
      });
      on(v, 'playing', function () {
        if (isAdVideo(v)) {
          setWatch(true);
          updateAdShield();
          skipAds();
          return;
        }
        setWatch(true);
        setVideo(v);
      });
      on(v, 'pause', function () {
        if (!isAdVideo(v)) saveProgress(true);
      });
      on(v, 'ended', function () {
        if (!isAdVideo(v)) onVideoEnded(v);
      });
      on(v, 'loadedmetadata', function () {
        if (!isAdVideo(v)) {
          setVideo(v);
          tryResume(v);
        }
      });
      on(v, 'timeupdate', function () {
        if (!isAdVideo(v)) saveProgress(false);
        ccTick(false);
      });
      on(v, 'seeking', function () { ccTick(true); });
      on(v, 'seeked', function () { ccTick(true); });
      on(v, 'ratechange', function () { ccTick(true); });
    });
  }

  function setVideo(v) {
    if (!v || S.video === v) return;
    S.video = v;
    S.content = contentInfo();
    S.resumeDoneFor = '';
    S.cc.video = v;
    loadOffset();
    startCc();
    setPlayerTitle();
    v.__idlixBound = v.__idlixBound || 1;
    tryResume(v);
    // Main video has metadata: the ad (if any) is over.
    if (S.adShield) S.adShield.classList.remove('is-on');
    tryAutoUnmute(v);
  }

  // Autoplay is a programmatic click, so the site starts the film muted.
  // Unmute the main video once, and again after the player settles.
  function tryAutoUnmute(v) {
    if (!S.autoUnmute || !v || isAdVideo(v)) return;
    S.autoUnmute = false;
    var apply = function () {
      try {
        if (!v.isConnected) return;
        v.muted = false;
        if (!v.volume) v.volume = 1;
      } catch (e) {}
    };
    apply();
    setTimeout(apply, 1200);
    setTimeout(apply, 3200);
  }

  function tryResume(v) {
    if (!v || !S.content) return;
    if (S.resumeDoneFor === S.content.id) return;
    var list = historyList();
    var rec = null;
    for (var i = 0; i < list.length; i++) {
      if (list[i] && list[i].id === S.content.id) { rec = list[i]; break; }
    }
    if (!rec) { S.resumeDoneFor = S.content.id; return; }
    var pos = Number(rec.pos) || 0;
    var dur = Number(rec.dur) || v.duration;
    if (pos < 12 || !dur || pos > dur * 0.95) {
      S.resumeDoneFor = S.content.id;
      return;
    }
    S.resumeDoneFor = S.content.id;
    var apply = function () {
      try {
        if (!v.duration || !isFinite(v.duration)) return;
        if (v.currentTime < 5 || Math.abs(v.currentTime - pos) > 30) {
          v.currentTime = Math.min(pos, v.duration - 3);
          S.resumeApplied = { pos: pos, until: now() + 6000 };
          toast('Melanjutkan dari <b>' + fmt(pos) + '</b>');
        }
      } catch (e) {}
    };
    setTimeout(apply, 700);
    setTimeout(function () {
      if (S.resumeApplied && now() < S.resumeApplied.until && v.currentTime < S.resumeApplied.pos - 20) {
        try { v.currentTime = S.resumeApplied.pos; } catch (e) {}
      }
    }, 2600);
  }

  function onVideoEnded(v) {
    if (!S.content) return;
    saveProgress(true);
    if (S.content.kind === 'episode') {
      var next = findNextEpisode();
      if (next) {
        showNext(next);
        return;
      }
    }
    toast('Selesai');
    setTimeout(function () { setWatch(false); }, 2500);
  }

  function findNextEpisode() {
    if (!S.content || S.content.kind !== 'episode') return null;
    var slug = S.content.slug;
    var season = S.content.season;
    var ep = S.content.episode;
    var links = $$('a[href]');
    var best = null;
    var bestEp = Infinity;
    for (var i = 0; i < links.length; i++) {
      var href = links[i].getAttribute('href') || '';
      var m = href.match(/\/series\/([^/]+)\/season\/(\d+)\/episode\/(\d+)/);
      if (!m || m[1] !== slug) continue;
      var s = parseInt(m[2], 10), e = parseInt(m[3], 10);
      if (s === season && e > ep && e < bestEp) {
        bestEp = e;
        best = { href: href, season: s, episode: e, title: (links[i].textContent || '').trim() };
      }
    }
    if (best) return best;
    // The site also exposes a plain next link on some layouts.
    var nextBtn = $$('a,button').find(function (el) {
      var t = ((el.getAttribute('aria-label') || '') + ' ' + (el.textContent || '')).toLowerCase();
      return t.indexOf('episode selanjutnya') >= 0 || t.indexOf('next episode') >= 0;
    });
    if (nextBtn) {
      var h = nextBtn.getAttribute('href') || (nextBtn.closest('a') && nextBtn.closest('a').getAttribute('href'));
      if (h) return { href: h, season: season, episode: ep + 1, title: 'Episode berikutnya' };
    }
    return null;
  }

  // ---------------------------------------------------------------- watch mode

  function setWatch(on) {
    if (S.watch === on) {
      if (on) applyWatchLayout();
      return;
    }
    S.watch = on;
    document.body.classList.toggle('idlix-watch', on);
    if (on) {
      applyWatchLayout();
      if (N) { try { N.setPlayerActive(true); } catch (e) {} }
      if (N && N.clearPendingPlay) { try { N.clearPendingPlay(); } catch (e) {} }
      try { window.scrollTo(0, 0); } catch (e) {}
      S.playerActiveAt = now();
    } else {
      clearWatchLayout();
      if (N) { try { N.setPlayerActive(false); } catch (e) {} }
      if (S.adShield) S.adShield.classList.remove('is-on');
      hideNext();
      document.body.classList.remove('idlix-controls');
      clearCcOverlay();
    }
    setPlayerTitle();
    ccTick(true);
  }

  function applyWatchLayout() {
    clearWatchLayout();
    var player = $('.hero-player-playing');
    if (!player) return;
    var node = player;
    var guard = 0;
    while (node && node !== document.body && guard++ < 8) {
      var parent = node.parentElement;
      if (!parent) break;
      Array.prototype.slice.call(parent.children).forEach(function (sib) {
        if (sib === node) return;
        var tag = sib.tagName;
        if (tag === 'SCRIPT' || tag === 'STYLE' || tag === 'LINK') return;
        if (sib.id && sib.id.indexOf('idlix-') === 0) return;
        sib.classList.add(WATCH_HIDE);
        S.watchHidden.push(sib);
      });
      node = parent;
      if (node.id === 'app' || node === document.body) break;
    }
  }

  function clearWatchLayout() {
    S.watchHidden.forEach(function (el) {
      try { el.classList.remove(WATCH_HIDE); } catch (e) {}
    });
    S.watchHidden = [];
    $$('.' + WATCH_HIDE).forEach(function (el) { el.classList.remove(WATCH_HIDE); });
  }

  function setPlayerTitle() {
    if (!S.watch || !S.content) {
      if (S.playerTitle) S.playerTitle.remove();
      S.playerTitle = null;
      return;
    }
    var info = pageInfo();
    var player = $('.hero-player-playing');
    if (!player) return;
    if (!S.playerTitle || !S.playerTitle.isConnected) {
      S.playerTitle = document.createElement('div');
      S.playerTitle.className = 'idlix-player-title';
      S.playerTitle.innerHTML = '<div class="idlix-player-title__brand">IDLIX TV</div>' +
        '<div class="idlix-player-title__name"></div>' +
        '<div class="idlix-player-title__meta"></div>';
      player.appendChild(S.playerTitle);
    }
    var name = info.title || 'Memutar';
    var meta = [];
    if (S.content.kind === 'episode') {
      meta.push('S' + S.content.season + ' E' + S.content.episode);
    } else {
      meta.push('Film');
    }
    if (S.cc.offset) meta.push('Subtitle ' + (S.cc.offset > 0 ? '+' : '') + (S.cc.offset / 1000).toFixed(1) + ' dtk');
    S.playerTitle.querySelector('.idlix-player-title__name').textContent = name;
    S.playerTitle.querySelector('.idlix-player-title__meta').textContent = meta.join(' · ');
  }

  function togglePlay() {
    var v = mainVideo() || S.video;
    if (!v) return;
    try {
      if (v.paused) v.play(); else v.pause();
    } catch (e) {}
  }

  function nudgeSubtitle(deltaMs) {
    if (!S.content) {
      toast('Buka pemutar untuk mengatur subtitle');
      return;
    }
    S.cc.offset = clamp(S.cc.offset + deltaMs, -10000, 10000);
    try { N && N.setSubtitleOffset(S.content.id, S.cc.offset); } catch (e) {}
    var text = (S.cc.offset > 0 ? '+' : '') + (S.cc.offset / 1000).toFixed(1) + ' dtk';
    toast('<b>Subtitle</b> ' + text);
    setPlayerTitle();
    ccTick(true);
  }

  function seekBy(sec) {
    var v = mainVideo() || S.video;
    if (!v || !v.duration || !isFinite(v.duration)) return;
    try {
      v.currentTime = clamp(v.currentTime + sec, 0, v.duration - 0.2);
      ccTick(true);
      showRing(sec > 0 ? '+10' : '-10');
    } catch (e) {}
  }

  // ---------------------------------------------------------------- controls & keys

  function visibleButtons() {
    var menu = $('.shaka-overflow-menu');
    var root = (menu && getComputedStyle(menu).display !== 'none') ? menu : $('.shaka-bottom-controls');
    if (!root) return [];
    return $$('button', root).filter(function (b) {
      return !b.disabled && b.offsetParent !== null && getComputedStyle(b).visibility !== 'hidden';
    });
  }

  function showControls() {
    S.controlsUntil = now() + 4500;
    var frame = $('.hero-player-frame');
    if (frame) {
      try {
        frame.dispatchEvent(new MouseEvent('mousemove', { bubbles: true, clientX: innerWidth / 2, clientY: innerHeight / 2 }));
      } catch (e) {}
    }
    var btns = visibleButtons();
    if (btns.length && !document.activeElement.closest('.shaka-bottom-controls,.shaka-overflow-menu')) {
      try { btns[0].focus(); } catch (e) {}
    }
  }

  function stepButtonFocus(dir) {
    var btns = visibleButtons();
    if (!btns.length) return false;
    var idx = btns.indexOf(document.activeElement);
    var next = idx < 0 ? (dir > 0 ? 0 : btns.length - 1) : clamp(idx + dir, 0, btns.length - 1);
    try { btns[next].focus(); } catch (e) {}
    return true;
  }

  function activateFocusedButton() {
    var el = document.activeElement;
    if (!el || !el.closest) return false;
    var label = (el.getAttribute('aria-label') || '') + ' ' + (el.textContent || '');
    var v = mainVideo() || S.video;
    if (/jeda|pause/i.test(label)) { if (v) { try { v.pause(); } catch (e) {} } return true; }
    if (/putar|play/i.test(label) && !/pemutar|player/i.test(label)) { if (v) { try { v.play(); } catch (e) {} } return true; }
    if (/matikan suara|mute/i.test(label)) { if (v) { v.muted = true; } return true; }
    if (/aktifkan suara|unmute/i.test(label)) { if (v) { v.muted = false; } return true; }
    if (/mundur|rewind/i.test(label)) { seekBy(-10); return true; }
    if (/maju|forward/i.test(label)) { seekBy(10); return true; }
    try { el.click(); } catch (e) {}
    return true;
  }

  function inShakaControls() {
    var ae = document.activeElement;
    return !!(ae && ae.closest && ae.closest('.shaka-controls-container'));
  }

  function focusables() {
    var sel = 'a[href],button:not([disabled]),input:not([disabled]),select:not([disabled]),textarea:not([disabled]),[tabindex]:not([tabindex="-1"])';
    var out = [];
    var all = $$(sel);
    for (var i = 0; i < all.length && out.length < 260; i++) {
      var el = all[i];
      if (el === document.body || el === document.documentElement) continue;
      if (el.closest('#idlix-idle,#idlix-adshield,#idlix-toast,#idlix-next,#idlix-cc')) continue;
      if (el.classList.contains('featured-hero') && el.getAttribute('role') === 'region') continue;
      // The billboard title and synopsis duplicate the Tonton button; keeping
      // them out of the D-pad path gives the same short path as a TV app.
      if (el.closest('.hero-title,.hero-summary')) continue;
      if (el.closest('.sr-only,.visually-hidden,.screen-reader-text')) continue;
      if (el.closest('[hidden],[aria-hidden="true"]')) continue;
      if (el.getAttribute('aria-hidden') === 'true') continue;
      if (el.hasAttribute('inert') || (el.closest && el.closest('[inert]'))) continue;
      var r = el.getBoundingClientRect();
      if (r.width < 6 || r.height < 6) continue;
      var cs = getComputedStyle(el);
      if (cs.visibility === 'hidden' || cs.display === 'none' || cs.opacity === '0') continue;
      out.push(el);
    }
    return out;
  }

  function focusElement(el) {
    if (!el) return false;
    try { el.focus({ preventScroll: true }); } catch (e) { try { el.focus(); } catch (e2) {} }
    try {
      var r = el.getBoundingClientRect();
      var inRow = el.closest('.content-row-scroll,.idlix-continue__scroll,.h-scroll-surface');
      if (inRow) {
        el.scrollIntoView({ block: 'center', inline: 'center', behavior: 'auto' });
      } else if (r.top < 8 || r.bottom > innerHeight - 8) {
        el.scrollIntoView({ block: 'nearest', inline: 'center', behavior: 'auto' });
      }
    } catch (e) {}
    return true;
  }

  function focusInitial() {
    if (document.visibilityState === 'hidden') return false;
    var target = null;
    var kind = routeKind();
    if (kind === 'home') {
      target = $('.hero-actions a.btn-gradient, .hero-actions a, .hero-actions button');
      if (!target) target = $('.idlix-continue__card');
    } else if (S.content) {
      target = $('button[aria-label="Play"], [aria-label="Play"]');
      if (!target) target = $('.content-action-btn');
    }
    if (!target) target = $('input[type="search"], input[type="text"]');
    if (target) return focusElement(target);
    return false;
  }

  function spatialNav(dir) {
    var cur = document.activeElement;
    if (!cur || cur === document.body || cur === document.documentElement || !cur.getBoundingClientRect) {
      return focusInitial();
    }
    var cr = cur.getBoundingClientRect();
    if (cr.width < 4 || cr.height < 4) return focusInitial();
    var ccx = (cr.left + cr.right) / 2;
    var ccy = (cr.top + cr.bottom) / 2;
    var list = focusables();
    var best = null;
    var bestScore = Infinity;
    var inHeader = !!(cur.closest && cur.closest('.site-header'));
    for (var i = 0; i < list.length; i++) {
      var el = list[i];
      if (el === cur || el.contains(cur)) continue;
      // When the page is scrolled the header is tucked away. Do not let a
      // fixed header item steal Up/Down from the row that is actually above.
      if (!inHeader && (window.scrollY || 0) > 80 && el.closest('.site-header')) continue;
      var r = el.getBoundingClientRect();
      var cx = (r.left + r.right) / 2;
      var cy = (r.top + r.bottom) / 2;
      var dx = cx - ccx;
      var dy = cy - ccy;
      var score;
      if (dir === 'right') {
        if (dx <= 4) continue;
        score = Math.abs(dx) + Math.abs(dy) * 2.6;
      } else if (dir === 'left') {
        if (dx >= -4) continue;
        score = Math.abs(dx) + Math.abs(dy) * 2.6;
      } else if (dir === 'down') {
        if (dy <= 4) continue;
        score = Math.abs(dy) + Math.abs(dx) * 1.9;
      } else {
        if (dy >= -4) continue;
        score = Math.abs(dy) + Math.abs(dx) * 1.9;
      }
      // Prefer targets that line up with the current element.
      var overlapY = Math.min(cr.bottom, r.bottom) - Math.max(cr.top, r.top);
      var overlapX = Math.min(cr.right, r.right) - Math.max(cr.left, r.left);
      if (dir === 'left' || dir === 'right') {
        if (overlapY > Math.min(cr.height, r.height) * 0.25) score -= 36;
      } else {
        if (overlapX > Math.min(cr.width, r.width) * 0.25) score -= 36;
      }
      if (score < bestScore) {
        bestScore = score;
        best = el;
      }
    }
    if (best) return focusElement(best);
    return false;
  }

  function handleKey(e) {
    var tag = (e.target && e.target.tagName) || '';
    if (tag === 'INPUT' || tag === 'TEXTAREA' || (e.target && e.target.isContentEditable)) return false;

    if (S.idleVisible) {
      hideIdle();
      e.preventDefault();
      e.stopPropagation();
      return true;
    }

    if (S.next) {
      if (e.key === 'Enter' || e.key === ' ') {
        goNext();
        e.preventDefault();
        return true;
      }
      if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
        var btns = $$('.idlix-next-actions button');
        var idx = btns.indexOf(document.activeElement);
        var n = e.key === 'ArrowRight' ? Math.min(btns.length - 1, idx + 1) : Math.max(0, idx - 1);
        if (btns[n]) btns[n].focus();
        e.preventDefault();
        return true;
      }
    }

    if (S.watch && (e.key === 'ArrowUp' || e.key === 'ArrowDown')) {
      if (now() < S.controlsUntil) {
        stepButtonFocus(e.key === 'ArrowDown' ? 1 : -1);
      } else {
        showControls();
      }
      e.preventDefault();
      e.stopPropagation();
      return true;
    }

    if (S.watch && now() < S.controlsUntil && inShakaControls()) {
      S.controlsUntil = now() + 4500;
      if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
        stepButtonFocus(e.key === 'ArrowRight' ? 1 : -1);
        e.preventDefault();
        return true;
      }
      if (e.key === 'Enter' || e.key === ' ') {
        activateFocusedButton();
        e.preventDefault();
        return true;
      }
      if (e.key === 'Escape') {
        if (document.activeElement && document.activeElement.blur) document.activeElement.blur();
        S.controlsUntil = 0;
        e.preventDefault();
        return true;
      }
    }

    if (S.watch) {
      if (e.key === 'Enter' || e.key === ' ') {
        togglePlay();
        e.preventDefault();
        e.stopPropagation();
        return true;
      }
      if (e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
        seekBy(e.key === 'ArrowLeft' ? -10 : 10);
        e.preventDefault();
        e.stopPropagation();
        return true;
      }
      if (e.key === '[' || e.key === ']') {
        nudgeSubtitle(e.key === '[' ? -250 : 250);
        e.preventDefault();
        return true;
      }
    }

    if (!S.watch) {
      if (e.key === 'ArrowLeft' || e.key === 'ArrowRight' || e.key === 'ArrowUp' || e.key === 'ArrowDown') {
        var dir = e.key.replace('Arrow', '').toLowerCase();
        if (spatialNav(dir)) {
          e.preventDefault();
          e.stopPropagation();
          return true;
        }
        // Never let Chromium's fallback spatial navigation land on the
        // billboard title/synopsis; keep the TV path on real actions.
        var fallback = null;
        if (dir === 'up') {
          fallback = $('.hero-actions a.btn-gradient, .hero-actions a, .hero-actions button') ||
            $('.site-header a, .site-header button, .site-logo-action');
        } else if (dir === 'down') {
          fallback = $('.idlix-continue__card') || $('.content-card > a') || $('.content-row-scroll a');
        }
        if (fallback && focusElement(fallback)) {
          e.preventDefault();
          e.stopPropagation();
          return true;
        }
      }
      if ((e.key === 'Enter' || e.key === ' ') &&
          (!document.activeElement || document.activeElement === document.body)) {
        if (focusInitial()) {
          e.preventDefault();
          e.stopPropagation();
          return true;
        }
      }
    }

    return false;
  }

  // ---------------------------------------------------------------- subtitles

  function parseTime(s) {
    if (!s) return null;
    var m = String(s).trim().match(/^(?:(\d+):)?(\d{1,2}):(\d{2})[.,](\d{1,3})$/);
    if (!m) return null;
    var ms = parseInt((m[4] + '000').slice(0, 3), 10);
    return (parseInt(m[1] || '0', 10) * 3600) + (parseInt(m[2], 10) * 60) + parseInt(m[3], 10) + ms / 1000;
  }

  function parseVtt(text) {
    if (!text) return [];
    text = text.replace(/^\uFEFF/, '').replace(/\r\n?/g, '\n');
    var mapOffset = 0;
    var map = text.match(/X-TIMESTAMP-MAP=LOCAL:([^,\s]+),MPEGTS:(\d+)/i);
    if (map) {
      var local = parseTime(map[1]);
      var mpeg = parseInt(map[2], 10) / 90000;
      if (local != null && isFinite(mpeg)) mapOffset = mpeg - local;
    }
    var blocks = text.split(/\n{2,}/);
    var cues = [];
    for (var i = 0; i < blocks.length; i++) {
      var lines = blocks[i].split('\n');
      if (!lines.length) continue;
      var timing = null;
      var textStart = 0;
      for (var j = 0; j < Math.min(lines.length, 3); j++) {
        if (lines[j].indexOf('-->') >= 0) { timing = lines[j]; textStart = j + 1; break; }
      }
      if (!timing) continue;
      var parts = timing.split('-->');
      var start = parseTime(parts[0]);
      var endRaw = (parts[1] || '').trim().split(/\s+/)[0];
      var end = parseTime(endRaw);
      if (start == null || end == null || end <= start) continue;
      var body = lines.slice(textStart).join('\n');
      body = body.replace(/<br\s*\/?>/gi, '\n').replace(/<[^>]*>/g, '');
      body = decodeEntities(body).replace(/\n{3,}/g, '\n\n').trim();
      if (!body) continue;
      cues.push({ start: start + mapOffset, end: end + mapOffset, text: body });
    }
    cues.sort(function (a, b) { return a.start - b.start; });
    return cues;
  }

  function captionEnabled() {
    var btns = $$('.shaka-caption-button');
    if (!btns.length) return true;
    for (var i = 0; i < btns.length; i++) {
      var b = btns[i];
      var st = (b.getAttribute('shaka-status') || '').toLowerCase();
      if (b.getAttribute('aria-pressed') === 'false') return false;
      if (st && (st.indexOf('nonaktif') >= 0 || st === 'off' || st.indexOf('mati') >= 0)) return false;
    }
    return true;
  }

  function captionLanguage() {
    var b = $('.shaka-caption-button');
    return b ? (b.getAttribute('shaka-status') || '').toLowerCase() : '';
  }

  function fetchSubtitle(url) {
    if (!url || S.cc.urls[url] || S.cc.loading[url]) return;
    S.cc.loading[url] = true;
    fetch(url, { credentials: 'omit', cache: 'no-store' })
      .then(function (r) { if (!r.ok) throw new Error('HTTP ' + r.status); return r.text(); })
      .then(function (text) {
        var cues = parseVtt(text);
        if (!cues.length) return;
        S.cc.urls[url] = { cues: cues, at: now() };
        S.cc.lastFetchAt = now();
        // Prefer the language currently selected by Shaka.
        chooseCues();
      })
      .catch(function (e) { log('subtitle fetch failed ' + e); })
      .then(function () { S.cc.loading[url] = false; });
  }

  function chooseCues() {
    var lang = captionLanguage();
    var keys = Object.keys(S.cc.urls);
    if (!keys.length) return;
    var chosen = null;
    if (lang) {
      for (var i = keys.length - 1; i >= 0; i--) {
        var u = keys[i].toLowerCase();
        if ((lang.indexOf('indones') >= 0 && /\/id\//.test(u)) ||
            (lang.indexOf('inggris') >= 0 && /\/en\//.test(u)) ||
            (lang.indexOf('english') >= 0 && /\/en\//.test(u)) ||
            (lang.indexOf('melayu') >= 0 && /\/ms\//.test(u))) {
          chosen = S.cc.urls[keys[i]];
          break;
        }
      }
    }
    if (!chosen) chosen = S.cc.urls[keys[keys.length - 1]];
    if (chosen && S.cc.cues !== chosen.cues) {
      S.cc.cues = chosen.cues;
      S.cc.lastText = '__reset__';
      ccTick(true);
    }
  }

  function scanSubtitleUrls() {
    try {
      var entries = performance.getEntriesByType('resource');
      for (var i = 0; i < entries.length; i++) {
        var n = entries[i].name || '';
        if (/\.vtt($|\?)/i.test(n) || /subtitle|caption/i.test(n)) fetchSubtitle(n);
      }
    } catch (e) {}
  }

  function ensureCcBox() {
    var player = $('.hero-player-playing');
    if (!player) return null;
    var box = $('#idlix-cc');
    if (!box || !box.isConnected) {
      box = document.createElement('div');
      box.id = 'idlix-cc';
      player.appendChild(box);
    }
    return box;
  }

  function loadOffset() {
    S.cc.contentId = S.content ? S.content.id : '';
    S.cc.offset = 0;
    try {
      if (N && S.cc.contentId) {
        var raw = N.getSubtitleOffset(S.cc.contentId);
        S.cc.offset = clamp(parseInt(raw, 10) || 0, -10000, 10000);
      }
    } catch (e) {}
  }

  function findCues(t) {
    var cues = S.cc.cues;
    if (!cues.length) return [];
    var lo = 0, hi = cues.length - 1, first = -1;
    while (lo <= hi) {
      var mid = (lo + hi) >> 1;
      if (cues[mid].end > t) { first = mid; hi = mid - 1; } else { lo = mid + 1; }
    }
    if (first < 0) return [];
    var out = [];
    for (var i = first; i < cues.length && cues[i].start <= t; i++) {
      if (cues[i].end > t) out.push(cues[i]);
    }
    return out;
  }

  function clearCcOverlay() {
    var box = $('#idlix-cc');
    if (box) box.textContent = '';
    document.body.classList.remove('idlix-cc-custom');
    S.cc.lastText = '';
  }

  function ccTick(force) {
    var v = S.cc.video || mainVideo();
    if (!v) {
      clearCcOverlay();
      return;
    }
    var box = ensureCcBox();
    if (!box) return;
    var enabled = captionEnabled();
    S.cc.enabled = enabled;
    if (!enabled || !S.cc.cues.length) {
      document.body.classList.remove('idlix-cc-custom');
      if (S.cc.lastText) {
        S.cc.lastText = '';
        box.textContent = '';
      }
      return;
    }
    document.body.classList.add('idlix-cc-custom');
    var t = (v.currentTime || 0) + (S.cc.offset / 1000);
    var active = findCues(t);
    var text = active.map(function (c) { return c.text; }).join('\n');
    if (!force && text === S.cc.lastText) return;
    S.cc.lastText = text;
    box.textContent = '';
    if (!text) return;
    var lines = text.split('\n');
    for (var i = 0; i < lines.length; i++) {
      if (!lines[i]) continue;
      var div = document.createElement('div');
      div.className = 'idlix-cc-line';
      div.textContent = lines[i];
      box.appendChild(div);
    }
  }

  function startCc() {
    if (!S.cc.video) return;
    var token = ++S.cc.token;
    S.cc.raf = 0;
    scanSubtitleUrls();
    if (S.cc.video.requestVideoFrameCallback) {
      var frame = function () {
        if (token !== S.cc.token) return;
        ccTick(false);
        if (S.cc.video) S.cc.raf = S.cc.video.requestVideoFrameCallback(frame);
      };
      S.cc.raf = S.cc.video.requestVideoFrameCallback(frame);
    } else {
      var loop = function () {
        if (token !== S.cc.token) return;
        ccTick(false);
        if (S.cc.video) S.cc.raf = requestAnimationFrame(loop);
      };
      S.cc.raf = requestAnimationFrame(loop);
    }
  }

  function nudgeForRemote(delta) {
    nudgeSubtitle(delta);
  }

  // ---------------------------------------------------------------- history row

  function groupedHistory() {
    var raw = historyList();
    var map = {};
    raw.forEach(function (r) {
      if (!r || !r.id) return;
      var key = r.kind === 'episode' && r.seriesId ? r.seriesId : r.id;
      if (!map[key] || (r.updatedAt || 0) > (map[key].updatedAt || 0)) map[key] = r;
    });
    var out = Object.keys(map).map(function (k) { return map[k]; });
    out.sort(function (a, b) { return (b.updatedAt || 0) - (a.updatedAt || 0); });
    return out.slice(0, 12);
  }

  function removeSiteContinueRows() {
    $$('section').forEach(function (sec) {
      if (sec.getAttribute('data-idlix-continue') === '1') return;
      var h = sec.querySelector('h2');
      var t = h ? (h.textContent || '').trim().toLowerCase() : '';
      if (t === 'lanjut nonton' || t === 'lanjutkan menonton' || t === 'continue watching') {
        sec.style.display = 'none';
      }
    });
  }

  function renderContinue() {
    var main = $('main.app-main');
    if (!main) return;
    var old = $('#idlix-continue');
    if (routeKind() !== 'home' || S.watch) {
      if (old) old.remove();
      return;
    }
    var list = groupedHistory();
    if (!list.length) {
      if (old) old.remove();
      return;
    }
    var sig = JSON.stringify(list.map(function (r) { return [r.id, r.updatedAt, r.pos]; }));
    if (old && S.historySig === sig) return;
    S.historySig = sig;
    if (old) old.remove();
    removeSiteContinueRows();

    var sec = document.createElement('section');
    sec.id = 'idlix-continue';
    sec.className = 'idlix-continue';
    sec.setAttribute('data-idlix-continue', '1');
    var head = document.createElement('div');
    head.className = 'idlix-continue__head';
    head.innerHTML = '<div class="idlix-continue__title">Lanjut Nonton</div>' +
      '<div class="idlix-continue__hint">Tekan OK untuk melanjutkan</div>';
    sec.appendChild(head);
    var scroll = document.createElement('div');
    scroll.className = 'idlix-continue__scroll';
    list.forEach(function (r) {
      var pct = r.dur ? clamp((r.pos / r.dur) * 100, 0, 100) : 0;
      var a = document.createElement('a');
      a.className = 'idlix-continue__card';
      a.href = r.path || ('/movie/' + (r.id || '').replace(/^movie\//, ''));
      var title = r.kind === 'episode' ? (r.seriesTitle || r.title || 'Serial') : (r.title || 'Film');
      var sub = r.kind === 'episode'
        ? ('S' + (r.season || 1) + ' E' + (r.episode || 1) + ' · ' + fmt(r.dur - r.pos) + ' tersisa')
        : (fmt(r.dur - r.pos) + ' tersisa');
      a.innerHTML = '<img loading="lazy" alt="" src="' + esc(r.backdrop || r.poster || '') + '">' +
        '<div class="idlix-continue__shade"></div>' +
        '<div class="idlix-continue__play"><span><svg width="18" height="18" viewBox="0 0 24 24" fill="currentColor"><path d="M8 5v14l11-7z"/></svg></span></div>' +
        '<div class="idlix-continue__meta"><div class="idlix-continue__name">' + esc(title) + '</div>' +
        '<div class="idlix-continue__sub">' + esc(sub) + '</div></div>' +
        '<div class="idlix-continue__bar"><i style="width:' + pct.toFixed(1) + '%"></i></div>';
      a.addEventListener('click', function () { S.resumeDoneFor = ''; });
      scroll.appendChild(a);
    });
    sec.appendChild(scroll);

    var hero = $('.featured-hero');
    if (hero && hero.parentElement) {
      hero.parentElement.insertBefore(sec, hero.nextSibling);
    } else {
      main.insertBefore(sec, main.firstChild);
    }
  }

  // ---------------------------------------------------------------- idle

  function idlePlaying() {
    var v = mainVideo();
    return !!(v && !v.paused && !v.ended);
  }

  function collectBackdrops() {
    var out = [];
    $$('.featured-hero img, .hero-billboard img, [class*="hero"] img, main img, img').forEach(function (img) {
      if (out.length >= 10) return;
      var src = img.currentSrc || img.src || '';
      if (!src || !/^https?:/.test(src)) return;
      if (!/image\.tmdb\.org\/t\/p\//.test(src)) return;
      if (/qq288|sponsor|blogger|avatar|icon|logo/i.test(src)) return;
      src = src.replace('/t/p/original/', '/t/p/w1280/')
        .replace(/\/(w185|w300|w342|w500)\//, '/w780/');
      if (out.indexOf(src) < 0) out.push(src);
    });
    if (!out.length) {
      var og = document.querySelector('meta[property="og:image"]');
      if (og && og.content) out.push(absolute(og.content));
    }
    return out.slice(0, 10);
  }

  function idleClock() {
    var d = new Date();
    var hh = d.getHours(), mm = d.getMinutes();
    var clock = $('#idlix-idle .idlix-idle-clock');
    if (clock) clock.textContent = (hh < 10 ? '0' : '') + hh + ':' + (mm < 10 ? '0' : '') + mm;
    var date = $('#idlix-idle .idlix-idle-date');
    if (date) {
      try {
        date.textContent = d.toLocaleDateString('id-ID', { weekday: 'long', day: 'numeric', month: 'long' });
      } catch (e) {
        date.textContent = d.toDateString();
      }
    }
  }

  function buildIdle() {
    if ($('#idlix-idle')) return $('#idlix-idle');
    var el = document.createElement('div');
    el.id = 'idlix-idle';
    el.innerHTML =
      '<div class="idlix-idle-bg" data-a></div>' +
      '<div class="idlix-idle-bg" data-b></div>' +
      '<div class="idlix-idle-shade"></div>' +
      '<div class="idlix-idle-box">' +
      '<div class="idlix-idle-brand"><strong>IDLIX</strong><span>TELEVISION</span></div>' +
      '<div class="idlix-idle-clock">--:--</div>' +
      '<div class="idlix-idle-date"></div>' +
      '<div class="idlix-idle-cont"><small>Lanjutkan menonton</small><b></b><em></em>' +
      '<div class="idlix-idle-progress"><i style="width:0%"></i></div></div>' +
      '</div>' +
      '<div class="idlix-idle-hint">Tekan tombol apa saja untuk kembali</div>';
    document.body.appendChild(el);
    return el;
  }

  function setIdleBackdrop(url) {
    var el = $('#idlix-idle');
    if (!el || !url) return;
    var a = el.querySelector('[data-a]');
    var b = el.querySelector('[data-b]');
    if (!a || !b) return;
    var incoming = a.classList.contains('is-on') ? b : a;
    var outgoing = incoming === a ? b : a;
    incoming.style.backgroundImage = 'url("' + String(url).replace(/"/g, '') + '")';
    incoming.classList.add('is-on');
    outgoing.classList.remove('is-on');
  }

  function nextIdleBackdrop() {
    if (!S.idleBgs.length) return;
    S.idleBgIndex = (S.idleBgIndex + 1) % S.idleBgs.length;
    setIdleBackdrop(S.idleBgs[S.idleBgIndex]);
  }

  function showIdle() {
    if (S.idleVisible || idlePlaying()) { armIdle(); return; }
    var el = buildIdle();
    S.idleBgs = collectBackdrops();
    S.idleBgIndex = -1;
    if (S.idleBgs.length) nextIdleBackdrop();
    idleClock();
    var v = mainVideo() || S.video;
    var cont = $('#idlix-idle .idlix-idle-cont');
    var list = groupedHistory();
    if (v && v.currentTime > 5 && v.paused) {
      cont.querySelector('small').textContent = 'Masih menonton?';
      cont.querySelector('b').textContent = pageInfo().title || 'Film';
      cont.querySelector('em').textContent = fmt(v.currentTime) + ' / ' + fmt(v.duration || 0);
      cont.querySelector('.idlix-idle-progress i').style.width =
        (v.duration ? clamp((v.currentTime / v.duration) * 100, 0, 100) : 0) + '%';
    } else if (list.length) {
      var r = list[0];
      cont.querySelector('small').textContent = 'Lanjutkan menonton';
      cont.querySelector('b').textContent = r.kind === 'episode' ? (r.seriesTitle || r.title) : (r.title || 'Film');
      cont.querySelector('em').textContent = r.kind === 'episode'
        ? ('S' + (r.season || 1) + ' E' + (r.episode || 1) + ' · ' + fmt(r.pos) + ' / ' + fmt(r.dur))
        : (fmt(r.pos) + ' / ' + fmt(r.dur));
      cont.querySelector('.idlix-idle-progress i').style.width =
        (r.dur ? clamp((r.pos / r.dur) * 100, 0, 100) : 0) + '%';
    } else {
      cont.querySelector('small').textContent = 'IDLIX TV';
      cont.querySelector('b').textContent = 'Tidak ada aktivitas';
      cont.querySelector('em').textContent = 'Pilih film atau serial untuk mulai menonton';
      cont.querySelector('.idlix-idle-progress i').style.width = '0%';
    }
    el.classList.add('is-on');
    S.idleVisible = true;
    S.idleClockTimer = setInterval(idleClock, 15000);
    if (S.idleBgs.length > 1) S.idleBgTimer = setInterval(nextIdleBackdrop, 9000);
    log('idle show');
  }

  function hideIdle() {
    if (!S.idleVisible) return;
    S.idleVisible = false;
    var el = $('#idlix-idle');
    if (el) el.classList.remove('is-on');
    clearInterval(S.idleClockTimer);
    clearInterval(S.idleBgTimer);
    S.idleClockTimer = 0;
    S.idleBgTimer = 0;
    log('idle hide');
  }

  function armIdle() {
    clearTimeout(S.idleTimer);
    S.idleTimer = 0;
    if (S.idleVisible || idlePlaying() || document.visibilityState === 'hidden') return;
    var v = mainVideo() || S.video;
    var delay = (v && v.paused && v.currentTime > 5) ? 90000 : 180000;
    S.idleTimer = setTimeout(showIdle, delay);
  }

  function activity() {
    if (S.idleVisible) {
      hideIdle();
      armIdle();
      return;
    }
    armIdle();
  }

  // ---------------------------------------------------------------- next episode

  function showNext(next) {
    hideNext();
    var title = next.title || ('Episode ' + next.episode);
    var el = document.createElement('div');
    el.id = 'idlix-next';
    el.innerHTML = '<div class="idlix-next-card">' +
      '<small>Episode berikutnya</small>' +
      '<b>' + esc(title) + '</b>' +
      '<p>Lanjut otomatis dalam <span class="idlix-next-count">8</span> detik.</p>' +
      '<div class="idlix-next-actions">' +
      '<button type="button" data-play>Putar sekarang</button>' +
      '<button type="button" data-cancel>Batal</button>' +
      '</div></div>';
    document.body.appendChild(el);
    S.next = { el: el, data: next };
    S.nextUrl = next.href;
    el.classList.add('is-on');
    var play = el.querySelector('[data-play]');
    var cancel = el.querySelector('[data-cancel]');
    on(play, 'click', function (e) { e.preventDefault(); goNext(); });
    on(cancel, 'click', function (e) { e.preventDefault(); hideNext(); });
    try { play.focus(); } catch (e) {}
    var left = 8;
    S.nextTimer = setInterval(function () {
      left--;
      var c = el.querySelector('.idlix-next-count');
      if (c) c.textContent = String(Math.max(0, left));
      if (left <= 0) goNext();
    }, 1000);
  }

  function hideNext() {
    clearInterval(S.nextTimer);
    S.nextTimer = 0;
    if (S.next) {
      try { S.next.el.remove(); } catch (e) {}
      S.next = null;
    }
    S.nextUrl = '';
  }

  function goNext() {
    var url = S.nextUrl;
    hideNext();
    if (url) location.href = url;
  }

  // ---------------------------------------------------------------- toast / ring

  function toast(html, ms) {
    var el = $('#idlix-toast');
    if (!el) {
      el = document.createElement('div');
      el.id = 'idlix-toast';
      document.body.appendChild(el);
    }
    el.innerHTML = html;
    el.classList.add('is-on');
    clearTimeout(S.toastTimer);
    S.toastTimer = setTimeout(function () { el.classList.remove('is-on'); }, ms || 2400);
  }

  function showRing(text) {
    var el = $('#idlix-ring');
    if (!el) {
      el = document.createElement('div');
      el.id = 'idlix-ring';
      document.body.appendChild(el);
    }
    el.textContent = text;
    el.classList.add('is-on');
    clearTimeout(el.__t);
    el.__t = setTimeout(function () { el.classList.remove('is-on'); }, 700);
  }

  // ---------------------------------------------------------------- route / cycle

  function onRoute(force) {
    var href = location.href;
    if (!force && href === S.lastHref) return;
    S.lastHref = href;
    saveNow();
    setWatch(false);
    hideNext();
    hideIdle();
    S.content = contentInfo();
    S.video = null;
    S.cc.video = null;
    S.cc.cues = [];
    S.cc.urls = {};
    S.cc.loading = {};
    S.cc.lastText = '';
    S.cc.offset = 0;
    S.resumeDoneFor = '';
    document.body.classList.remove('idlix-cc-custom');
    if (S.playerTitle) { S.playerTitle.remove(); S.playerTitle = null; }
    S.readyAt = now() + 250;
    setTimeout(function () {
      bindVideos();
      var v = mainVideo();
      if (v) setVideo(v);
      renderContinue();
      cleanAds();
      armIdle();
      setTimeout(focusInitial, 700);
      autoplayPending();
    }, 350);
  }

  function tick() {
    bindVideos();
    if (S.watch) {
      if (!$('.hero-player-playing') && now() - S.playerActiveAt > 2500) setWatch(false);
      else {
        applyWatchLayout();
        var v = mainVideo() || S.video;
        if (v) setVideo(v);
        var shown = $('.shaka-controls-container[shown="true"]');
        document.body.classList.toggle('idlix-controls', !!shown);
      }
    } else {
      document.body.classList.toggle('idlix-controls', false);
    }
    updateAdShield();
    if (now() > S.controlsUntil && inShakaControls()) {
      try { document.activeElement.blur(); } catch (e) {}
    }
    if (S.watch) scanSubtitleUrls();
    ccTick(false);
    if (now() > S.readyAt) {
      cleanAds();
      if (routeKind() === 'home' && !S.watch) renderContinue();
      var sig = historyRaw();
      if (sig !== S.historySigRaw) {
        S.historySigRaw = sig;
        if (routeKind() === 'home') renderContinue();
      }
    }
    if (location.href !== S.lastHref) onRoute(false);
  }

  // ---------------------------------------------------------------- boot

  // The local UI sets a native flag right before navigating to the site page.
  // Keep clicking the site's Play action until the player reports watch mode;
  // the page can be a SPA route and take a few seconds to hydrate.
  function autoplayPending() {
    if (!N || typeof N.isPendingPlay !== 'function' || !N.isPendingPlay()) return;
    if (S.watch) return;
    var tries = 0;
    var timer = setInterval(function () {
      if (!N || !N.isPendingPlay || !N.isPendingPlay() || S.watch) {
        clearInterval(timer);
        return;
      }
      var btn = $('button[aria-label="Play"], [aria-label="Play"]');
      if (!btn) btn = $('.hero-actions a.btn-gradient, .hero-actions a, .hero-actions button');
      if (!btn) btn = $('.content-action-btn');
      if (btn) {
        S.autoUnmute = true;
        try { btn.click(); } catch (e) {}
      }
      if (++tries > 60) clearInterval(timer);
    }, 500);
  }

  function boot() {
    blockPopups();
    bindVideos();
    var v = mainVideo();
    if (v) setVideo(v);
    armIdle();
    S.readyAt = now() + 3000;
    setTimeout(function () {
      cleanAds();
      renderContinue();
    }, 3100);

    ['keydown', 'mousedown', 'touchstart', 'wheel', 'pointerdown'].forEach(function (ev) {
      window.addEventListener(ev, function (e) {
        if (ev === 'keydown' && handleKey(e)) return;
        activity();
      }, true);
    });
    on(document, 'click', function () { activity(); }, true);
    on(window, 'scroll', function () {
      document.body.classList.toggle('idlix-scrolled', (window.scrollY || 0) > 80);
      activity();
    }, { passive: true });
    on(document, 'focusin', function (e) {
      var el = e.target;
      if (!el || !el.closest) return;
      if (el.closest('.site-header')) {
        document.body.classList.add('idlix-nav-focus');
      } else {
        document.body.classList.remove('idlix-nav-focus');
      }
      if (el.closest('.content-row-scroll,.idlix-continue__scroll,.h-scroll-surface')) {
        try { el.scrollIntoView({ block: 'nearest', inline: 'center', behavior: 'auto' }); } catch (err) {}
      }
      activity();
    });
    on(document, 'visibilitychange', function () {
      if (document.visibilityState === 'hidden') saveNow();
      else armIdle();
    });
    on(window, 'pagehide', saveNow);
    on(window, 'beforeunload', saveNow);
    on(window, 'popstate', function () { onRoute(true); });

    try {
      new PerformanceObserver(function (list) {
        list.getEntries().forEach(function (entry) {
          var n = entry.name || '';
          if (/\.vtt($|\?)/i.test(n) || /subtitle|caption/i.test(n)) fetchSubtitle(n);
        });
      }).observe({ type: 'resource', buffered: true });
    } catch (e) {}

    setInterval(tick, 1000);
    setTimeout(focusInitial, 1400);
    setInterval(function () {
      var v = mainVideo() || S.video;
      if (v && !v.paused && !isAdVideo(v)) saveProgress(false);
    }, 5000);
    setInterval(function () {
      if (routeKind() === 'home' && !S.watch) renderContinue();
    }, 4000);

    window.IdlixTV = {
      version: VERSION,
      refresh: function () { onRoute(true); },
      handleBack: function () {
        if (S.idleVisible) { hideIdle(); return true; }
        if (S.next) { hideNext(); return true; }
        if (S.watch) {
          var menu = $('.shaka-overflow-menu');
          if (menu && getComputedStyle(menu).display !== 'none') {
            try {
              document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
            } catch (e) {}
            return true;
          }
          // v3: the local UI is behind the site player; leave the whole site
          // page instead of showing its heavy detail page again. Pause first:
          // the page can stay in the WebView back/forward cache, and a hidden
          // video would otherwise keep playing audio and saving progress.
          try {
            $$('video').forEach(function (v) {
              try { v.pause(); v.muted = true; } catch (e) {}
            });
            saveNow();
          } catch (e) {}
          if (N && N.playerClosedByBack) {
            try { N.playerClosedByBack(); } catch (e) {}
            return true;
          }
          var close = $('.hero-player-titlebar button[aria-label="Tutup pemutar"]');
          if (close) { try { close.click(); } catch (e) {} return true; }
          setWatch(false);
          return true;
        }
        return false;
      },
      nudgeSubtitle: nudgeSubtitle,
      nudgeForRemote: nudgeForRemote,
      togglePlay: togglePlay,
      showIdle: showIdle,
      hideIdle: hideIdle,
      save: saveNow,
      debug: function () {
        return {
          route: routeKind(), watch: S.watch, content: S.content,
          video: S.video ? { t: S.video.currentTime, dur: S.video.duration, paused: S.video.paused } : null,
          cues: S.cc.cues.length, offset: S.cc.offset, history: historyList().length,
          ad: adSignals(), captions: captionEnabled()
        };
      }
    };

    // Re-apply the shell when React swaps a large part of the page.
    var lastMain = null;
    setInterval(function () {
      var main = $('main.app-main');
      if (main !== lastMain) {
        lastMain = main;
        bindVideos();
        cleanAds();
      }
    }, 2500);

    autoplayPending();
    log('IDLIX TV ' + VERSION + ' booted at ' + location.href);
  }

  if (document.readyState === 'loading') {
    on(document, 'DOMContentLoaded', boot);
  } else {
    boot();
  }
})();
