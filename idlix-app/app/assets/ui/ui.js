/* IDLIX TV 3.0 — local browse UI.
 *
 * The page is served from /__idlix_tv__/ under the IDLIX origin, so every
 * /api call is same-origin with the WebView's cookies and user agent. The
 * site's own Next.js app is only loaded when the user presses Play; this file
 * never touches the player DOM.
 */
(function () {
  'use strict';

  var TMDB = 'https://image.tmdb.org/t/p/';
  var HOME = '#/home';
  var IDLE_MS = 180000;

  var S = {
    rows: [],
    row: 0,
    col: 0,
    route: '',
    homeData: null,
    heroItem: null,
    seed: null,
    detail: null,
    detailSeason: 0,
    detailEpisodes: [],
    detailSeasonData: null,
    search: { q: '', seq: 0, timer: 0, results: [], total: 0 },
    list: { kind: '', page: 1 },
    history: [],
    idle: false,
    idleTimer: 0,
    idleClockTimer: 0,
    toastTimer: 0,
    readySent: false
  };

  // ---------------------------------------------------------------- helpers

  function $(sel, root) { return (root || document).querySelector(sel); }
  function $$(sel, root) { return Array.prototype.slice.call((root || document).querySelectorAll(sel)); }
  function on(el, ev, fn, opt) { if (el) el.addEventListener(ev, fn, opt || false); }
  function clamp(v, a, b) { return Math.max(a, Math.min(b, v)); }
  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function tmdb(path, size) {
    if (!path) return '';
    path = String(path);
    if (/^https?:\/\//i.test(path)) return path;
    if (path.charAt(0) !== '/') path = '/' + path;
    return TMDB + size + path;
  }
  function yearOf(s) { return String(s || '').slice(0, 4); }
  function fmt(sec) {
    sec = Math.max(0, Math.round(Number(sec) || 0));
    var h = Math.floor(sec / 3600);
    var m = Math.floor((sec % 3600) / 60);
    var s = sec % 60;
    return (h > 0 ? h + ':' + (m < 10 ? '0' : '') : '') + m + ':' + (s < 10 ? '0' : '') + s;
  }
  function native() { return window.IdlixNative || null; }
  function bridge(name, arg) {
    var n = native();
    if (!n || typeof n[name] !== 'function') return null;
    try { return arg === undefined ? n[name]() : n[name](arg); } catch (e) { return null; }
  }
  function playIcon() {
    return '<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="M8 5v14l11-7z"/></svg>';
  }

  function toast(message, ms) {
    var el = $('#toast');
    if (!el) return;
    el.textContent = String(message || '');
    el.classList.add('is-on');
    clearTimeout(S.toastTimer);
    S.toastTimer = setTimeout(function () { el.classList.remove('is-on'); }, ms || 2400);
  }

  // ---------------------------------------------------------------- api

  function cacheKey(kind, path) { return 'idlix-ui:' + kind + ':' + path; }

  function cacheRead(key) {
    try {
      var raw = sessionStorage.getItem(key);
      if (!raw) return null;
      var parsed = JSON.parse(raw);
      if (!parsed || typeof parsed.at !== 'number') return null;
      return parsed;
    } catch (e) { return null; }
  }

  function cacheWrite(key, data) {
    try {
      sessionStorage.setItem(key, JSON.stringify({ at: Date.now(), data: data }));
    } catch (e) {}
  }

  function api(path, opts) {
    opts = opts || {};
    var ttl = opts.ttl || 10 * 60 * 1000;
    var key = opts.cache ? cacheKey(opts.cache, path) : '';
    if (key) {
      var cached = cacheRead(key);
      if (cached && Date.now() - cached.at < ttl) {
        return Promise.resolve(cached.data);
      }
    }
    return fetch('/api' + path, {
      credentials: 'same-origin',
      cache: 'no-store',
      headers: { 'Accept': 'application/json' }
    }).then(function (res) {
      if (!res.ok) throw new Error('HTTP ' + res.status);
      return res.text().then(function (text) {
        var data;
        try { data = JSON.parse(text); } catch (e) {
          throw new Error('Respons API tidak valid');
        }
        if (key) cacheWrite(key, data);
        return data;
      });
    }).catch(function (e) {
      if (e && e.message && (e.message.indexOf('HTTP ') === 0 || e.message === 'Respons API tidak valid')) {
        throw e;
      }
      throw new Error('Server IDLIX tidak bisa dihubungi. Periksa koneksi internet TV, lalu coba lagi.');
    });
  }

  // ---------------------------------------------------------------- data

  function normalizeItem(raw, fallbackType) {
    if (!raw) return null;
    if (raw.contentType === 'episode' && raw.series) {
      var ser = raw.series || {};
      var seasonNumber = raw.season ? raw.season.seasonNumber : 0;
      return {
        type: 'series',
        title: ser.title || 'Serial',
        slug: ser.slug || '',
        posterPath: ser.posterPath || '',
        backdropPath: ser.backdropPath || '',
        poster: tmdb(ser.posterPath, 'w342'),
        backdrop: tmdb(ser.backdropPath, 'w780'),
        still: tmdb(raw.stillPath, 'w300'),
        year: yearOf(ser.firstAirDate),
        rating: '',
        runtime: 0,
        quality: '',
        overview: '',
        genres: [],
        seasons: 0,
        episodes: raw.episodeNumber || 0,
        season: seasonNumber,
        episode: raw.episodeNumber || 0,
        episodeName: raw.name || '',
        wide: true
      };
    }
    var base = raw.content || raw;
    var outer = raw.contentType || '';
    var type;
    if (fallbackType === 'series' || base.contentType === 'tv_series' || outer === 'tv_series') type = 'series';
    else if (fallbackType === 'movie' || base.contentType === 'movie' || outer === 'movie') type = 'movie';
    else if (base.numberOfSeasons || base.firstAirDate) type = 'series';
    else type = 'movie';

    var genres = (base.genres || []).map(function (g) {
      return typeof g === 'string' ? g : (g && g.name);
    }).filter(Boolean);

    return {
      type: type,
      title: base.title || base.name || 'Tanpa judul',
      slug: base.slug || '',
      posterPath: base.posterPath || '',
      backdropPath: base.backdropPath || '',
      poster: tmdb(base.posterPath, 'w342'),
      backdrop: tmdb(base.backdropPath, 'w780'),
      still: tmdb(base.stillPath, 'w300'),
      year: yearOf(base.releaseDate || base.firstAirDate || base.airDate),
      rating: base.voteAverage != null && Number(base.voteAverage) > 0 ? String(base.voteAverage) : '',
      runtime: Number(base.runtime) || 0,
      quality: base.quality || '',
      overview: base.overview || '',
      genres: genres,
      seasons: Number(base.numberOfSeasons) || 0,
      episodes: Number(base.numberOfEpisodes) || 0,
      season: 0,
      episode: 0,
      episodeName: '',
      wide: false
    };
  }

  function normalizeDetail(raw, type) {
    var item = normalizeItem(raw, type);
    if (!item) return null;
    item.seasonsList = (raw.seasons || []).map(function (s) {
      return {
        number: Number(s.seasonNumber) || 0,
        name: s.name || ('Season ' + s.seasonNumber),
        count: Number(s.episodeCount) || 0
      };
    }).filter(function (s) { return s.number > 0; });
    item.raw = raw;
    return item;
  }

  function getHistoryList() {
    var raw = bridge('getHistory');
    if (!raw) return [];
    try {
      var list = JSON.parse(String(raw));
      return Array.isArray(list) ? list : [];
    } catch (e) { return []; }
  }

  function groupedHistory() {
    var map = {};
    getHistoryList().forEach(function (r) {
      if (!r || !r.id) return;
      var key = (r.kind === 'episode' && r.seriesId) ? r.seriesId : r.id;
      if (!map[key] || (Number(r.updatedAt) || 0) > (Number(map[key].updatedAt) || 0)) {
        map[key] = r;
      }
    });
    var out = Object.keys(map).map(function (k) { return map[k]; });
    out.sort(function (a, b) {
      return (Number(b.updatedAt) || 0) - (Number(a.updatedAt) || 0);
    });
    return out.slice(0, 12);
  }

  function historyForSeries(slug) {
    var target = 'series/' + slug;
    var best = null;
    getHistoryList().forEach(function (r) {
      if (!r) return;
      if (r.seriesId !== target && String(r.id || '').indexOf(target + '/') !== 0) return;
      if (!best || (Number(r.updatedAt) || 0) > (Number(best.updatedAt) || 0)) best = r;
    });
    return best;
  }

  // ---------------------------------------------------------------- shell

  function buildShell() {
    var app = $('#app');
    app.innerHTML =
      '<header class="topbar">' +
        '<div class="brand">IDLIX <small>TELEVISION</small></div>' +
        '<nav class="nav" id="nav">' +
          '<button data-focus data-nav="home">Beranda</button>' +
          '<button data-focus data-nav="movies">Film</button>' +
          '<button data-focus data-nav="series">Serial</button>' +
          '<button data-focus data-nav="search">Cari</button>' +
        '</nav>' +
        '<div class="topbar-hint">OK pilih · ←→ geser</div>' +
      '</header>' +
      '<main id="view"></main>' +
      '<div id="toast" role="status"></div>' +
      '<div id="idle" aria-hidden="true"></div>';

    on($('#nav'), 'click', function (e) {
      var btn = e.target.closest ? e.target.closest('[data-nav]') : null;
      if (!btn) return;
      var nav = btn.getAttribute('data-nav');
      if (nav === 'home') go(HOME);
      else if (nav === 'movies') go('#/list/movies?page=1');
      else if (nav === 'series') go('#/list/series?page=1');
      else if (nav === 'search') go('#/search');
    });

    on($('#view'), 'click', function (e) {
      var el = e.target.closest ? e.target.closest('[data-act]') : null;
      if (!el) return;
      handleAction(el);
    });

    on(document, 'error', function (e) {
      if (e.target && e.target.tagName === 'IMG') e.target.style.visibility = 'hidden';
    }, true);
  }

  function setActiveNav(hash) {
    var active = '';
    if (hash === HOME || hash.indexOf('#/home') === 0) active = 'home';
    else if (hash.indexOf('#/list/movies') === 0 || hash.indexOf('#/movie/') === 0) active = 'movies';
    else if (hash.indexOf('#/list/series') === 0 || hash.indexOf('#/series/') === 0) active = 'series';
    else if (hash.indexOf('#/search') === 0) active = 'search';
    $$('#nav [data-nav]').forEach(function (btn) {
      btn.classList.toggle('is-active', btn.getAttribute('data-nav') === active);
    });
  }

  // ---------------------------------------------------------------- focus

  function collectRows() {
    S.rows = [];
    var nav = $('#nav');
    if (nav) {
      var navItems = $$('[data-focus]', nav).filter(function (el) { return !el.disabled; });
      if (navItems.length) S.rows.push({ el: nav, items: navItems, fixed: true });
    }
    $$('#view [data-focus-row]').forEach(function (row) {
      var items = $$('[data-focus]', row).filter(function (el) {
        return !el.disabled && el.offsetParent !== null;
      });
      if (items.length) S.rows.push({ el: row, items: items });
    });
  }

  function scrollRow(row, el) {
    if (!row.el || row.el.scrollWidth <= row.el.clientWidth + 4) return;
    var target = el.offsetLeft - (row.el.clientWidth - el.offsetWidth) / 2;
    row.el.scrollLeft = clamp(target, 0, row.el.scrollWidth - row.el.clientWidth);
  }

  function scrollPage(row) {
    if (!row || row.fixed) return;
    var rect = row.el.getBoundingClientRect();
    var safeTop = 78;
    var safeBottom = window.innerHeight - 28;
    if (rect.top < safeTop) {
      window.scrollBy(0, rect.top - safeTop);
    } else if (rect.bottom > safeBottom) {
      var delta = Math.min(rect.bottom - safeBottom, Math.max(0, rect.top - safeTop));
      window.scrollBy(0, delta);
    }
  }

  function focusAt(row, col) {
    if (!S.rows.length) return false;
    row = clamp(row, 0, S.rows.length - 1);
    var r = S.rows[row];
    if (!r || !r.items.length) return false;
    col = clamp(col, 0, r.items.length - 1);
    var el = r.items[col];
    S.row = row;
    S.col = col;
    try { el.focus({ preventScroll: true }); } catch (e) {
      try { el.focus(); } catch (e2) {}
    }
    scrollRow(r, el);
    scrollPage(r);
    return true;
  }

  function focusElement(el) {
    if (!el) return false;
    for (var i = 0; i < S.rows.length; i++) {
      var idx = S.rows[i].items.indexOf(el);
      if (idx >= 0) return focusAt(i, idx);
    }
    return false;
  }

  function move(dir) {
    if (!S.rows.length) return;
    if (dir === 'left' || dir === 'right') {
      var r = S.rows[S.row];
      if (!r) return;
      var next = S.col + (dir === 'right' ? 1 : -1);
      if (next >= 0 && next < r.items.length) focusAt(S.row, next);
      return;
    }
    var row = S.row;
    for (var i = 0; i < S.rows.length; i++) {
      row += (dir === 'down' ? 1 : -1);
      if (row < 0 || row >= S.rows.length) return;
      if (S.rows[row] && S.rows[row].items.length) {
        focusAt(row, S.col);
        return;
      }
    }
  }

  function isInput(el) {
    if (!el) return false;
    return el.tagName === 'INPUT' || el.tagName === 'TEXTAREA' || el.isContentEditable;
  }

  function focusFirstSearchResult() {
    var box = $('#search-results');
    if (!box) return false;
    for (var i = 0; i < S.rows.length; i++) {
      if (box.contains(S.rows[i].el)) return focusAt(i, 0);
    }
    return false;
  }

  function onKey(e) {
    if (S.idle) {
      hideIdle();
      e.preventDefault();
      e.stopPropagation();
      return;
    }
    activity();
    if (isInput(e.target)) {
      if (e.key === 'ArrowDown') {
        if (focusFirstSearchResult()) {
          e.preventDefault();
          e.stopPropagation();
        }
      }
      return;
    }
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp' || e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
      e.preventDefault();
      e.stopPropagation();
      move(e.key.replace('Arrow', '').toLowerCase());
      return;
    }
    if (e.key === 'Enter' || e.key === ' ') {
      var active = document.activeElement;
      if (active && active.click) {
        e.preventDefault();
        active.click();
      }
    }
  }

  // ---------------------------------------------------------------- components

  function metaHTML(item) {
    var parts = [];
    if (item.year) parts.push(esc(item.year));
    if (item.rating) parts.push('★ ' + esc(item.rating));
    if (item.quality) parts.push('<i>' + esc(item.quality) + '</i>');
    if (item.type === 'series' && item.seasons) parts.push(esc(item.seasons + ' Season'));
    if (item.type === 'movie' && item.runtime) parts.push(esc(item.runtime + ' mnt'));
    if (item.genres && item.genres.length) parts.push(esc(item.genres.slice(0, 2).join(', ')));
    return '<div class="hero-meta">' + parts.map(function (p, i) {
      return (i ? '<span class="dot">·</span>' : '') + p;
    }).join('') + '</div>';
  }

  function detailMetaHTML(item) {
    var parts = [];
    if (item.year) parts.push(esc(item.year));
    if (item.rating) parts.push('★ ' + esc(item.rating));
    if (item.quality) parts.push('<i>' + esc(item.quality) + '</i>');
    if (item.type === 'series' && item.seasons) parts.push(esc(item.seasons + ' Season'));
    if (item.type === 'series' && item.episodes) parts.push(esc(item.episodes + ' Episode'));
    if (item.type === 'movie' && item.runtime) parts.push(esc(item.runtime + ' mnt'));
    if (item.genres && item.genres.length) parts.push(esc(item.genres.slice(0, 3).join(', ')));
    return '<div class="detail-meta">' + parts.map(function (p, i) {
      return (i ? '<span class="dot">·</span>' : '') + p;
    }).join('') + '</div>';
  }

  function cardHTML(item) {
    if (!item || !item.slug) return '';
    if (item.wide) {
      return '<button class="card card--wide" data-focus data-act="open" data-type="' + esc(item.type) +
        '" data-slug="' + esc(item.slug) + '" aria-label="' + esc(item.title) + '">' +
        '<span class="card__poster">' +
          (item.still || item.poster ? '<img loading="lazy" decoding="async" src="' + esc(item.still || item.poster) + '" alt="">' : '') +
        '</span>' +
        '<span class="card__shade"></span>' +
        '<span class="card__wide-meta"><b>' + esc(item.title) + '</b><span>' +
          esc('S' + (item.season || '?') + ' E' + (item.episode || '?') + (item.episodeName ? ' · ' + item.episodeName : '')) +
        '</span></span>' +
      '</button>';
    }
    var sub = [];
    if (item.year) sub.push(item.year);
    if (item.type === 'series' && item.seasons) sub.push(item.seasons + ' Season');
    if (item.rating) sub.push('★ ' + item.rating);
    return '<button class="card" data-focus data-act="open" data-type="' + esc(item.type) +
      '" data-slug="' + esc(item.slug) + '" aria-label="' + esc(item.title) + '">' +
      '<span class="card__poster">' +
        (item.poster ? '<img loading="lazy" decoding="async" src="' + esc(item.poster) + '" alt="">' : '') +
      '</span>' +
      '<span class="card__title">' + esc(item.title) + '</span>' +
      '<span class="card__sub">' + esc(sub.join(' · ')) + '</span>' +
    '</button>';
  }

  function continueCardHTML(rec) {
    var pct = rec.dur ? clamp((Number(rec.pos) / Number(rec.dur)) * 100, 0, 100) : 0;
    var title = rec.kind === 'episode'
      ? (rec.seriesTitle || rec.title || 'Serial')
      : (rec.title || 'Film');
    var sub = rec.kind === 'episode'
      ? ('S' + (rec.season || 1) + ' E' + (rec.episode || 1) + ' · ' + fmt((Number(rec.dur) || 0) - (Number(rec.pos) || 0)) + ' tersisa')
      : (fmt((Number(rec.dur) || 0) - (Number(rec.pos) || 0)) + ' tersisa');
    var image = rec.backdrop || rec.poster || '';
    return '<button class="card card--wide card--continue" data-focus data-act="continue" data-path="' +
      esc(rec.path || '') + '" aria-label="' + esc('Lanjutkan ' + title) + '">' +
      '<span class="card__poster">' +
        (image ? '<img loading="lazy" decoding="async" src="' + esc(image) + '" alt="">' : '') +
      '</span>' +
      '<span class="card__shade"></span>' +
      '<span class="card__play">' + playIcon() + '</span>' +
      '<span class="card__wide-meta"><b>' + esc(title) + '</b><span>' + esc(sub) + '</span></span>' +
      '<span class="card__progress"><i style="width:' + pct.toFixed(1) + '%"></i></span>' +
    '</button>';
  }

  function rowHTML(title, items, opts) {
    opts = opts || {};
    if (!items || !items.length) return '';
    var cards = items.map(function (item) { return cardHTML(item); }).join('');
    return '<section class="row-section">' +
      '<div class="row-head"><h2>' + esc(title || 'Rekomendasi') + '</h2></div>' +
      '<div class="row" data-focus-row>' + cards + '</div>' +
    '</section>';
  }

  function continueSection() {
    var list = groupedHistory();
    if (!list.length) return '';
    return '<section class="row-section" id="continue-row">' +
      '<div class="row-head"><h2>Lanjut Nonton</h2><small>Tekan OK untuk melanjutkan</small></div>' +
      '<div class="row" data-focus-row>' + list.map(continueCardHTML).join('') + '</div>' +
    '</section>';
  }

  function chunk(list, size) {
    var out = [];
    for (var i = 0; i < list.length; i += size) out.push(list.slice(i, i + size));
    return out;
  }

  function gridColumns() {
    var w = document.documentElement.clientWidth || window.innerWidth || 962;
    return clamp(Math.floor((w - 80 + 14) / 190), 3, 6);
  }

  function episodeColumns() {
    var w = document.documentElement.clientWidth || window.innerWidth || 962;
    return clamp(Math.floor((w - 80 + 14) / 290), 2, 4);
  }

  function gridHTML(items, columns) {
    return chunk(items, columns).map(function (row) {
      return '<div class="grid-row" data-focus-row>' +
        row.map(cardHTML).join('') +
      '</div>';
    }).join('');
  }

  // ---------------------------------------------------------------- home

  function skeleton() {
    $('#view').innerHTML =
      '<div class="skeleton-hero"></div>' +
      '<div class="rows">' +
        '<div class="skeleton-row"><b></b><div class="skeleton-cards">' +
          '<i></i><i></i><i></i><i></i><i></i><i></i>' +
        '</div></div>' +
        '<div class="skeleton-row"><b></b><div class="skeleton-cards">' +
          '<i></i><i></i><i></i><i></i><i></i><i></i>' +
        '</div></div>' +
      '</div>';
  }

  function renderHome() {
    S.seed = null;
    var cached = cacheRead(cacheKey('home', '/homepage'));
    if (cached) {
      renderHomeData(cached.data);
      return;
    }
    skeleton();
    api('/homepage', { cache: 'home' }).then(function (data) {
      if (S.route !== HOME) return;
      renderHomeData(data);
    }).catch(function (e) {
      if (S.route !== HOME) return;
      renderError('Beranda tidak bisa dimuat', e, function () { renderRoute(); });
    });
  }

  function renderHomeData(data) {
    S.homeData = data;
    S.history = getHistoryList();
    var above = data.above || [];
    var below = data.below || [];
    var featured = null;
    for (var i = 0; i < above.length; i++) {
      if (above[i].type === 'featured' && above[i].data && above[i].data.length) {
        featured = above[i];
        break;
      }
    }
    if (!featured) {
      for (var j = 0; j < above.length; j++) {
        if (above[j].data && above[j].data.length) { featured = above[j]; break; }
      }
    }
    var hero = featured ? normalizeItem(featured.data[0], featured.data[0].contentType === 'tv_series' ? 'series' : null) : null;
    S.heroItem = hero;

    var html = '';
    if (hero) {
      var bg = tmdb(hero.backdropPath, 'w1280');
      var isSeries = hero.type === 'series';
      html += '<section class="hero">' +
        (bg ? '<img class="hero-bg" src="' + esc(bg) + '" alt="">' : '') +
        '<div class="hero-shade"></div>' +
        '<div class="hero-copy">' +
          '<h1 class="hero-title">' + esc(hero.title) + '</h1>' +
          metaHTML(hero) +
          (hero.overview ? '<p class="hero-summary">' + esc(hero.overview) + '</p>' : '') +
          '<div class="hero-actions" data-focus-row>' +
            '<button class="btn btn--primary" data-focus data-act="hero-primary" aria-label="' +
              esc(isSeries ? 'Lihat episode' : 'Putar') + '">' + playIcon() +
              (isSeries ? 'Episode' : 'Putar') + '</button>' +
            (isSeries ? '' : '<button class="btn" data-focus data-act="hero-detail" aria-label="Info">Info</button>') +
          '</div>' +
        '</div>' +
      '</section>';
    }

    var rows = '';
    rows += continueSection();

    if (featured) {
      var rest = featured.data.slice(1).map(function (raw) {
        return normalizeItem(raw, raw.contentType === 'tv_series' ? 'series' : null);
      }).filter(function (x) { return x && x.slug; });
      rows += rowHTML(featured.title && featured.title !== 'Featured' ? featured.title : 'Film Pilihan', rest);
    }

    function appendModules(modules) {
      modules.forEach(function (mod) {
        if (!mod || !mod.data || !mod.data.length) return;
        if (featured && mod === featured) return;
        var wide = mod.type === 'latest_episodes';
        var items = mod.data.map(function (raw) {
          var fallback = wide ? 'series' : (mod.type === 'latest_series' ? 'series' : null);
          return normalizeItem(raw, fallback);
        }).filter(function (x) { return x && x.slug; });
        if (!items.length) return;
        var title = mod.title || (mod.type === 'tmdb_trending' ? 'Trending di TMDB' : 'Rekomendasi');
        rows += rowHTML(title, items, { wide: wide });
      });
    }
    appendModules(above);
    appendModules(below);

    $('#view').innerHTML = html + '<div class="rows">' + rows + '</div>';
    collectRows();
    var primary = $('.hero-actions .btn--primary', $('#view'));
    if (primary) focusElement(primary);
    markReady();
  }

  // ---------------------------------------------------------------- list

  function listTitle(kind) { return kind === 'series' ? 'Serial' : 'Film'; }

  function renderList(kind, page) {
    S.seed = null;
    S.list.kind = kind;
    S.list.page = page;
    var path = '/' + kind + '?page=' + page + '&limit=24';
    var cached = cacheRead(cacheKey('list', path));
    if (cached) {
      renderListData(kind, page, cached.data);
      return;
    }
    $('#view').innerHTML = '<div class="page"><div class="page-head"><div><h1>' + listTitle(kind) +
      '</h1><p>Memuat halaman ' + page + '…</p></div></div><div class="grid">' +
      '<div class="grid-row">' +
        '<div class="card"><span class="card__poster"></span></div>'.repeat(gridColumns()) +
      '</div></div></div>';
    api(path, { cache: 'list' }).then(function (data) {
      if (S.route.indexOf('#/list/' + kind) !== 0) return;
      renderListData(kind, page, data);
    }).catch(function (e) {
      if (S.route.indexOf('#/list/' + kind) !== 0) return;
      renderError('Daftar tidak bisa dimuat', e, function () { renderRoute(); });
    });
  }

  function renderListData(kind, page, data) {
    var items = (data.data || []).map(function (raw) {
      return normalizeItem(raw, kind === 'series' ? 'series' : 'movie');
    }).filter(function (x) { return x && x.slug; });
    var pg = data.pagination || {};
    var totalPages = Math.max(1, Number(pg.totalPages) || 1);
    var total = Number(pg.total) || items.length;
    page = clamp(page, 1, totalPages);
    S.list.page = page;

    var html = '<div class="page">' +
      '<div class="page-head"><div><h1>' + listTitle(kind) + '</h1>' +
      '<p>' + total.toLocaleString('id-ID') + ' judul · halaman ' + page + ' dari ' + totalPages + '</p></div></div>' +
      '<div class="grid">' + gridHTML(items, gridColumns()) + '</div>' +
      '<div class="pager" data-focus-row>' +
        '<button data-focus data-act="list-page" data-kind="' + esc(kind) + '" data-page="' + (page - 1) + '"' +
          (page <= 1 ? ' disabled' : '') + '>Sebelumnya</button>' +
        '<button data-focus data-act="list-page" data-kind="' + esc(kind) + '" data-page="' + (page + 1) + '"' +
          (page >= totalPages ? ' disabled' : '') + '>Berikutnya</button>' +
      '</div>' +
    '</div>';
    $('#view').innerHTML = html;
    collectRows();
    var first = $('#view .grid-row [data-focus]');
    if (first) focusElement(first);
    else {
      var pager = $('#view .pager [data-focus]:not([disabled])');
      if (pager) focusElement(pager);
    }
    markReady();
  }

  // ---------------------------------------------------------------- detail

  function detailHeroHTML(item) {
    var bg = tmdb(item.backdropPath, 'w1280');
    var isSeries = item.type === 'series';
    return '<section class="detail-hero">' +
      (bg ? '<img class="detail-bg" src="' + esc(bg) + '" alt="">' : '') +
      '<div class="detail-shade"></div>' +
      '<div class="detail-copy">' +
        '<h1 class="detail-title">' + esc(item.title) + '</h1>' +
        detailMetaHTML(item) +
        (item.overview ? '<p class="detail-overview">' + esc(item.overview) + '</p>' : '') +
        '<div class="detail-actions" data-focus-row>' +
          '<button class="btn btn--primary" data-focus data-act="play-' + (isSeries ? 'series' : 'movie') +
            '" aria-label="' + esc(isSeries ? 'Putar episode' : 'Putar') + '">' + playIcon() +
            (isSeries ? 'Putar' : 'Putar') + '</button>' +
          '<button class="btn" data-focus data-act="back" aria-label="Kembali">Kembali</button>' +
        '</div>' +
      '</div>' +
    '</section>';
  }

  function renderDetail(type, slug) {
    var path = '/' + (type === 'series' ? 'series' : 'movies') + '/' + encodeURIComponent(slug);
    var cached = cacheRead(cacheKey('detail', path));
    var seed = S.seed && S.seed.slug === slug && S.seed.type === type ? S.seed : null;
    if (cached) {
      var item = normalizeDetail(cached.data, type);
      if (item) {
        renderDetailData(item);
        return;
      }
    }
    if (seed) {
      $('#view').innerHTML = detailHeroHTML(seed) +
        '<div class="detail-body">' + (type === 'series'
          ? '<h2 class="section-title">Episode</h2><p class="search-help">Memuat episode…</p>'
          : '') + '</div>';
      collectRows();
      var primary = $('#view .detail-actions .btn--primary');
      if (primary) focusElement(primary);
    } else {
      $('#view').innerHTML = '<div class="detail-hero"><div class="detail-shade"></div>' +
        '<div class="detail-copy"><h1 class="detail-title">Memuat…</h1></div></div>';
    }
    api(path, { cache: 'detail' }).then(function (data) {
      if (S.route.indexOf('#/' + type + '/') !== 0) return;
      var full = normalizeDetail(data, type);
      if (!full) throw new Error('Data kosong');
      renderDetailData(full);
    }).catch(function (e) {
      if (S.route.indexOf('#/' + type + '/') !== 0) return;
      if (seed) {
        toast('Detail gagal dimuat');
      } else {
        renderError('Detail tidak bisa dimuat', e, function () { renderRoute(); });
      }
    });
  }

  function defaultSeason(item) {
    if (!item.seasonsList || !item.seasonsList.length) return 0;
    var rec = historyForSeries(item.slug);
    if (rec && rec.season) {
      for (var i = 0; i < item.seasonsList.length; i++) {
        if (item.seasonsList[i].number === Number(rec.season)) return Number(rec.season);
      }
    }
    return item.seasonsList[0].number;
  }

  function renderDetailData(item) {
    S.detail = item;
    var html = detailHeroHTML(item) + '<div class="detail-body">';
    if (item.type === 'series') {
      html += '<h2 class="section-title">Episode</h2>';
      if (item.seasonsList.length) {
        html += '<div class="season-row" id="season-row" data-focus-row>' +
          item.seasonsList.map(function (s) {
            return '<button class="season-btn" data-focus data-act="season" data-season="' + s.number + '"' +
              ' data-slug="' + esc(item.slug) + '">' + esc(s.name) + '</button>';
          }).join('') +
        '</div>' +
        '<div id="episodes"></div>';
      } else {
        html += '<p class="search-help">Episode belum tersedia.</p>';
      }
    }
    html += '</div>';
    $('#view').innerHTML = html;
    collectRows();
    var primary = $('#view .detail-actions .btn--primary');
    if (primary) focusElement(primary);
    markReady();
    if (item.type === 'series' && item.seasonsList.length) {
      loadSeason(item.slug, defaultSeason(item), false);
    }
  }

  function renderEpisodes(item, episodes) {
    var box = $('#episodes');
    if (!box) return;
    if (!episodes || !episodes.length) {
      box.innerHTML = '<p class="search-help">Belum ada episode di season ini.</p>';
      collectRows();
      return;
    }
    box.innerHTML = chunk(episodes, episodeColumns()).map(function (row) {
      return '<div class="episode-row" data-focus-row>' + row.map(function (ep) {
        var still = tmdb(ep.stillPath, 'w300') || tmdb(item.backdropPath, 'w300');
        return '<button class="episode" data-focus data-act="play-episode" data-slug="' + esc(item.slug) +
          '" data-season="' + (S.detailSeason || 0) + '" data-episode="' + (ep.episodeNumber || 0) + '"' +
          ' aria-label="' + esc('Episode ' + ep.episodeNumber + ' ' + (ep.name || '')) + '">' +
          '<span class="episode__still">' +
            (still ? '<img loading="lazy" decoding="async" src="' + esc(still) + '" alt="">' : '') +
          '</span>' +
          '<span class="episode__num">E' + esc(ep.episodeNumber) + '</span>' +
          '<span class="episode__name">' + esc(ep.name || ('Episode ' + ep.episodeNumber)) + '</span>' +
          '<span class="episode__meta">' + esc([ep.runtime ? ep.runtime + ' mnt' : '', ep.airDate || ''].filter(Boolean).join(' · ')) + '</span>' +
        '</button>';
      }).join('') + '</div>';
    }).join('');
    collectRows();
  }

  function loadSeason(slug, number, focusSeason) {
    if (!slug || !number) return;
    S.detailSeason = number;
    $$('#season-row .season-btn').forEach(function (btn) {
      btn.classList.toggle('is-active', Number(btn.getAttribute('data-season')) === number);
    });
    var path = '/series/' + encodeURIComponent(slug) + '/season/' + number;
    var cached = cacheRead(cacheKey('season', path));
    if (cached) {
      var seasonData = cached.data && cached.data.season ? cached.data.season : {};
      S.detailEpisodes = seasonData.episodes || [];
      renderEpisodes(S.detail, S.detailEpisodes);
      if (focusSeason) focusSeasonButton(number);
      return;
    }
    var box = $('#episodes');
    if (box) box.innerHTML = '<p class="search-help">Memuat episode…</p>';
    api(path, { cache: 'season' }).then(function (data) {
      if (!S.detail || S.detail.slug !== slug || S.detailSeason !== number) return;
      S.detailSeasonData = data;
      S.detailEpisodes = (data.season && data.season.episodes) || [];
      renderEpisodes(S.detail, S.detailEpisodes);
      if (focusSeason) focusSeasonButton(number);
    }).catch(function () {
      if (box) box.innerHTML = '<p class="search-help">Episode gagal dimuat. Tekan OK untuk coba lagi.</p>';
      toast('Episode gagal dimuat');
    });
  }

  function focusSeasonButton(number) {
    var btn = $('#season-row .season-btn[data-season="' + number + '"]');
    if (btn) focusElement(btn);
  }

  // ---------------------------------------------------------------- search

  function renderSearch(q) {
    S.seed = null;
    S.search.q = q || '';
    S.search.results = [];
    $('#view').innerHTML = '<div class="search">' +
      '<form class="search-form" id="search-form" data-focus-row>' +
        '<input class="search-input" id="search-input" data-focus type="search" autocomplete="off" ' +
          'autocapitalize="off" spellcheck="false" placeholder="Cari film atau serial…" value="' + esc(q || '') + '">' +
      '</form>' +
      '<p class="search-help" id="search-help">Ketik judul, lalu tekan OK. Tekan bawah untuk hasil.</p>' +
      '<div class="search-results" id="search-results"></div>' +
    '</div>';

    var input = $('#search-input');
    var form = $('#search-form');
    on(input, 'input', function () {
      clearTimeout(S.search.timer);
      S.search.timer = setTimeout(function () {
        doSearch(input.value.trim(), false);
      }, 350);
    });
    on(form, 'submit', function (e) {
      e.preventDefault();
      var value = input.value.trim();
      var hash = '#/search' + (value ? '?q=' + encodeURIComponent(value) : '');
      history.replaceState(null, '', hash);
      doSearch(value, true);
      input.focus();
    });
    collectRows();
    if (q) doSearch(q, false);
    setTimeout(function () { if (S.route.indexOf('#/search') === 0) input.focus(); }, 60);
    markReady();
  }

  function doSearch(q, immediate) {
    var seq = ++S.search.seq;
    S.search.q = q;
    var box = $('#search-results');
    var help = $('#search-help');
    if (!q) {
      if (box) box.innerHTML = '';
      if (help) help.textContent = 'Ketik judul, lalu tekan OK. Tekan bawah untuk hasil.';
      S.search.results = [];
      collectRows();
      return;
    }
    if (help) help.textContent = 'Mencari "' + q + '"…';
    if (box && immediate) box.innerHTML = '<p class="search-help">Mencari…</p>';
    api('/search?q=' + encodeURIComponent(q), { cache: false }).then(function (data) {
      if (seq !== S.search.seq || S.route.indexOf('#/search') !== 0) return;
      var items = (data.results || []).map(function (raw) {
        return normalizeItem(raw, raw.contentType === 'tv_series' ? 'series' : 'movie');
      }).filter(function (x) { return x && x.slug; }).slice(0, 24);
      S.search.results = items;
      S.search.total = Number(data.total) || items.length;
      renderSearchResults(items, q);
    }).catch(function () {
      if (seq !== S.search.seq) return;
      if (box) box.innerHTML = '<p class="search-help">Pencarian gagal. Coba lagi.</p>';
      if (help) help.textContent = '';
    });
  }

  function renderSearchResults(items, q) {
    var box = $('#search-results');
    var help = $('#search-help');
    if (!box) return;
    if (!items.length) {
      box.innerHTML = '<p class="search-help">Tidak ada hasil untuk "' + esc(q) + '".</p>';
      if (help) help.textContent = '';
      collectRows();
      return;
    }
    if (help) help.textContent = S.search.total + ' hasil untuk "' + q + '"';
    box.innerHTML = gridHTML(items, gridColumns());
    collectRows();
  }

  // ---------------------------------------------------------------- errors

  function renderError(title, err, retry) {
    var msg = 'Periksa koneksi, lalu coba lagi.';
    if (err && err.message) msg = err.message;
    $('#view').innerHTML = '<div class="error-card">' +
      '<h2>' + esc(title) + '</h2>' +
      '<p>' + esc(msg) + '</p>' +
      '<button class="btn btn--primary" data-focus data-act="retry">Coba lagi</button>' +
    '</div>';
    collectRows();
    var btn = $('#view .error-card .btn');
    if (btn) focusElement(btn);
    markReady();
  }

  // ---------------------------------------------------------------- actions

  function openDetail(type, slug, seed) {
    S.seed = seed || null;
    go('#/' + (type === 'series' ? 'series' : 'movie') + '/' + encodeURIComponent(slug));
  }

  function playPath(path) {
    if (!path) return;
    if (!native()) {
      toast('Mode dev: pemutar hanya tersedia di TV');
      return;
    }
    bridge('setPendingPlay', true);
    location.href = path;
  }

  function playMovie(slug) {
    playPath('/movie/' + encodeURIComponent(slug));
  }

  function playEpisode(slug, season, episode) {
    playPath('/series/' + encodeURIComponent(slug) + '/season/' + season + '/episode/' + episode);
  }

  function playSeries(slug) {
    var rec = historyForSeries(slug);
    if (rec && rec.season && rec.episode && Number(rec.season) === Number(S.detailSeason)) {
      playEpisode(slug, rec.season, rec.episode);
      return;
    }
    if (S.detailEpisodes && S.detailEpisodes.length) {
      var first = S.detailEpisodes[0];
      playEpisode(slug, S.detailSeason, first.episodeNumber);
      return;
    }
    if (S.detailSeason) {
      toast('Menyiapkan episode…');
      loadSeason(slug, S.detailSeason, false);
    } else {
      toast('Episode belum tersedia');
    }
  }

  function handleAction(el) {
    var act = el.getAttribute('data-act');
    if (!act) return;
    if (act === 'hero-primary') {
      var hero = S.heroItem;
      if (!hero) return;
      if (hero.type === 'series') openDetail('series', hero.slug, hero);
      else playMovie(hero.slug);
      return;
    }
    if (act === 'hero-detail') {
      if (S.heroItem) openDetail(S.heroItem.type, S.heroItem.slug, S.heroItem);
      return;
    }
    if (act === 'open') {
      var type = el.getAttribute('data-type') || 'movie';
      var slug = el.getAttribute('data-slug') || '';
      var seed = null;
      if (S.heroItem && S.heroItem.slug === slug) seed = S.heroItem;
      openDetail(type, slug, seed);
      return;
    }
    if (act === 'continue') {
      playPath(el.getAttribute('data-path') || '');
      return;
    }
    if (act === 'play-movie') {
      if (S.detail) playMovie(S.detail.slug);
      return;
    }
    if (act === 'play-series') {
      if (S.detail) playSeries(S.detail.slug);
      return;
    }
    if (act === 'play-episode') {
      playEpisode(
        el.getAttribute('data-slug') || '',
        Number(el.getAttribute('data-season')) || 0,
        Number(el.getAttribute('data-episode')) || 0
      );
      return;
    }
    if (act === 'season') {
      var slug = el.getAttribute('data-slug') || (S.detail && S.detail.slug) || '';
      var season = Number(el.getAttribute('data-season')) || 0;
      loadSeason(slug, season, true);
      return;
    }
    if (act === 'list-page') {
      var kind = el.getAttribute('data-kind') || 'movies';
      var page = Number(el.getAttribute('data-page')) || 1;
      go('#/list/' + kind + '?page=' + page);
      return;
    }
    if (act === 'back') {
      if (history.length > 1) history.back();
      else go(HOME);
      return;
    }
    if (act === 'retry') {
      renderRoute();
    }
  }

  // ---------------------------------------------------------------- router

  function go(hash) {
    if (location.hash === hash) {
      renderRoute();
      return;
    }
    location.hash = hash;
  }

  function parseHash(hash) {
    var h = hash || HOME;
    var qIndex = h.indexOf('?');
    var path = qIndex >= 0 ? h.slice(0, qIndex) : h;
    var qs = qIndex >= 0 ? h.slice(qIndex + 1) : '';
    return { path: path, query: qs };
  }

  function renderRoute() {
    var h = location.hash || HOME;
    if (!location.hash) {
      history.replaceState(null, '', HOME);
      h = HOME;
    }
    S.route = h;
    setActiveNav(h);
    var parsed = parseHash(h);
    var path = parsed.path;

    if (path === HOME || path === '#/' || path === '#') {
      renderHome();
      return;
    }
    if (path.indexOf('#/movie/') === 0) {
      renderDetail('movie', decodeURIComponent(path.slice(8)));
      return;
    }
    if (path.indexOf('#/series/') === 0) {
      renderDetail('series', decodeURIComponent(path.slice(9)));
      return;
    }
    if (path.indexOf('#/list/') === 0) {
      var rest = path.slice(7);
      var parts = rest.split('/');
      var kind = parts[0] === 'series' ? 'series' : 'movies';
      var params = new URLSearchParams(parsed.query);
      var page = clamp(parseInt(params.get('page') || '1', 10) || 1, 1, 10000);
      renderList(kind, page);
      return;
    }
    if (path.indexOf('#/search') === 0) {
      var sp = new URLSearchParams(parsed.query);
      renderSearch(sp.get('q') || '');
      return;
    }
    go(HOME);
  }

  // ---------------------------------------------------------------- idle

  function buildIdle() {
    var idle = $('#idle');
    if (!idle || idle.childElementCount) return;
    idle.innerHTML =
      '<div class="idle-bg" id="idle-bg"></div>' +
      '<div class="idle-shade"></div>' +
      '<div class="idle-box">' +
        '<div class="idle-brand"><strong>IDLIX</strong><span>TELEVISION</span></div>' +
        '<div class="idle-clock" id="idle-clock">--:--</div>' +
        '<div class="idle-date" id="idle-date"></div>' +
        '<div class="idle-cont">' +
          '<small id="idle-small">Lanjutkan menonton</small>' +
          '<b id="idle-title"></b>' +
          '<em id="idle-sub"></em>' +
          '<div class="idle-progress"><i id="idle-bar" style="width:0%"></i></div>' +
        '</div>' +
      '</div>' +
      '<div class="idle-hint">Tekan tombol apa saja untuk kembali</div>';
  }

  function idleClock() {
    var d = new Date();
    var clock = $('#idle-clock');
    var date = $('#idle-date');
    if (clock) {
      clock.textContent = (d.getHours() < 10 ? '0' : '') + d.getHours() + ':' +
        (d.getMinutes() < 10 ? '0' : '') + d.getMinutes();
    }
    if (date) {
      try {
        date.textContent = d.toLocaleDateString('id-ID', { weekday: 'long', day: 'numeric', month: 'long' });
      } catch (e) {
        date.textContent = d.toDateString();
      }
    }
  }

  function idleHistory() {
    var list = groupedHistory();
    if (list.length) return list[0];
    return null;
  }

  function updateIdle() {
    buildIdle();
    idleClock();
    var bg = '';
    if (S.homeData) {
      var modules = (S.homeData.above || []).concat(S.homeData.below || []);
      for (var i = 0; i < modules.length; i++) {
        if (modules[i].data && modules[i].data.length) {
          var item = normalizeItem(modules[i].data[0], modules[i].data[0].contentType === 'tv_series' ? 'series' : null);
          if (item && item.backdrop) { bg = item.backdrop; break; }
        }
      }
    }
    var rec = idleHistory();
    if (!bg && rec) bg = rec.backdrop || rec.poster || '';
    var bgEl = $('#idle-bg');
    if (bgEl && bg) bgEl.style.backgroundImage = 'url("' + String(bg).replace(/"/g, '') + '")';

    var small = $('#idle-small');
    var title = $('#idle-title');
    var sub = $('#idle-sub');
    var bar = $('#idle-bar');
    if (rec) {
      small.textContent = 'Lanjutkan menonton';
      title.textContent = rec.kind === 'episode' ? (rec.seriesTitle || rec.title) : (rec.title || 'Film');
      sub.textContent = rec.kind === 'episode'
        ? ('S' + (rec.season || 1) + ' E' + (rec.episode || 1) + ' · ' + fmt(rec.pos) + ' / ' + fmt(rec.dur))
        : (fmt(rec.pos) + ' / ' + fmt(rec.dur));
      bar.style.width = (rec.dur ? clamp((rec.pos / rec.dur) * 100, 0, 100) : 0) + '%';
    } else {
      small.textContent = 'IDLIX TV';
      title.textContent = 'Tidak ada aktivitas';
      sub.textContent = 'Pilih film atau serial untuk mulai menonton';
      bar.style.width = '0%';
    }
  }

  function showIdle() {
    if (S.idle || document.visibilityState === 'hidden') return;
    updateIdle();
    var idle = $('#idle');
    if (idle) {
      idle.classList.add('is-on');
      idle.setAttribute('aria-hidden', 'false');
    }
    S.idle = true;
    clearInterval(S.idleClockTimer);
    S.idleClockTimer = setInterval(idleClock, 15000);
  }

  function hideIdle() {
    if (!S.idle) return;
    S.idle = false;
    var idle = $('#idle');
    if (idle) {
      idle.classList.remove('is-on');
      idle.setAttribute('aria-hidden', 'true');
    }
    clearInterval(S.idleClockTimer);
    S.idleClockTimer = 0;
    armIdle();
  }

  function armIdle() {
    clearTimeout(S.idleTimer);
    S.idleTimer = 0;
    if (S.idle || document.visibilityState === 'hidden') return;
    S.idleTimer = setTimeout(showIdle, IDLE_MS);
  }

  function activity() {
    if (S.idle) {
      hideIdle();
      return;
    }
    armIdle();
  }

  // ---------------------------------------------------------------- boot

  function markReady() {
    if (S.readySent) return;
    S.readySent = true;
    requestAnimationFrame(function () {
      bridge('uiReady');
    });
  }

  function refreshAfterPlayer() {
    if (S.route !== HOME) return;
    if (!S.homeData) return;
    if (S.idle) return;
    // Rebuild the continue row from SharedPreferences without touching the API.
    var rows = $('#view .rows');
    if (!rows) return;
    var section = $('#continue-row');
    var newHtml = continueSection();
    if (newHtml) {
      if (section) section.outerHTML = newHtml;
      else rows.insertAdjacentHTML('afterbegin', newHtml);
    } else if (section) {
      section.remove();
    }
    collectRows();
  }

  function handleBack() {
    if (S.idle) {
      hideIdle();
      return true;
    }
    var active = document.activeElement;
    if (active && isInput(active)) {
      active.blur();
      return true;
    }
    if (location.hash && location.hash !== HOME) {
      history.back();
      return true;
    }
    return false;
  }

  function boot() {
    buildShell();
    history.scrollRestoration = 'manual';
    window.IdlixUI = {
      handleBack: handleBack,
      refresh: renderRoute,
      showIdle: showIdle,
      hideIdle: hideIdle,
      version: '3.0.0'
    };

    on(window, 'hashchange', renderRoute);
    on(window, 'keydown', onKey, true);
    ['pointerdown', 'touchstart', 'wheel', 'scroll'].forEach(function (ev) {
      on(window, ev, activity, { passive: true });
    });
    on(window, 'pageshow', function (e) {
      if (e.persisted) refreshAfterPlayer();
      armIdle();
    });
    on(document, 'visibilitychange', function () {
      if (document.visibilityState === 'hidden') {
        clearTimeout(S.idleTimer);
      } else {
        refreshAfterPlayer();
        armIdle();
      }
    });

    renderRoute();
    armIdle();
  }

  if (document.readyState === 'loading') {
    on(document, 'DOMContentLoaded', boot);
  } else {
    boot();
  }
})();
