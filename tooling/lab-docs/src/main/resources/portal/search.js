/*
 * Search for the Interview Lab portal. It mirrors SearchIndex.java, which is the reference, and
 * SearchScriptContractTest compares the two. It makes no network request of its own: the index is a
 * script that this file adds to the page the first time the search box gets focus, so the site works
 * when opened from a file.
 *
 * Page contract (all optional: without the form, the script does nothing):
 *   <form id="labSearch" role="search" hidden>   shown by this script
 *   <input id="labSearchInput" type="search">    the query
 *   <div id="labSearchResults">                  the results; marked aria-live="polite"
 * The ids contain a capital letter, which heading ids (always lower case) never do, so no heading of a
 * page can take one.
 *   the script element carries data-index (address of search-index.js) and data-root (address of the
 *   site root); both are written as the page would write them, and both default to the directory of
 *   this script.
 */
(function () {
  'use strict';

  var VERSION = 1;
  var LIMIT = 20;

  var LETTER = /^\p{L}$/u;
  var DIGIT = /^\p{Nd}$/u;
  var LOWER = /^\p{Ll}$/u;
  var UPPER = /^\p{Lu}$/u;

  function boundary(previous, current) {
    return (LOWER.test(previous) && UPPER.test(current)) ||
      (LETTER.test(previous) && DIGIT.test(current)) ||
      (DIGIT.test(previous) && LETTER.test(current));
  }

  function addIfLongEnough(word, out) {
    if (Array.from(word).length >= 2) {
      out.push(word.toLowerCase());
    }
  }

  function flush(piece, out) {
    if (piece.length === 0) {
      return;
    }
    var word = piece.join('');
    addIfLongEnough(word, out);
    var parts = [];
    var current = [piece[0]];
    for (var i = 1; i < piece.length; i++) {
      if (boundary(piece[i - 1], piece[i])) {
        parts.push(current.join(''));
        current = [];
      }
      current.push(piece[i]);
    }
    parts.push(current.join(''));
    if (parts.length > 1) {
      for (var p = 0; p < parts.length; p++) {
        addIfLongEnough(parts[p], out);
      }
    }
  }

  /** The tokens of a text: NFC, split on everything that is not a letter or digit, camel-case and digit parts too. */
  function tokens(text) {
    var out = [];
    var piece = [];
    var chars = Array.from(String(text).normalize('NFC'));
    for (var i = 0; i < chars.length; i++) {
      if (LETTER.test(chars[i]) || DIGIT.test(chars[i])) {
        piece.push(chars[i]);
      } else {
        flush(piece, out);
        piece = [];
      }
    }
    flush(piece, out);
    return out;
  }

  /** The index of the first term that is not less than token (terms are sorted by code unit). */
  function firstAtLeast(terms, token) {
    var low = 0;
    var high = terms.length;
    while (low < high) {
      var middle = (low + high) >>> 1;
      if (terms[middle] < token) {
        low = middle + 1;
      } else {
        high = middle;
      }
    }
    return low;
  }

  function startsWith(term, prefix) {
    return term.length >= prefix.length && term.slice(0, prefix.length) === prefix;
  }

  /** The best hits of a query, as { url, title, breadcrumb, score }, best first. */
  function query(index, text, limit) {
    var queryTokens = tokens(text);
    if (queryTokens.length === 0 || limit <= 0) {
      return [];
    }
    var total = null;
    for (var t = 0; t < queryTokens.length; t++) {
      var token = queryTokens[t];
      var best = new Map();
      for (var i = firstAtLeast(index.terms, token); i < index.terms.length && startsWith(index.terms[i], token); i++) {
        var factor = index.terms[i] === token ? 2 : 1;
        var posting = index.postings[i];
        for (var p = 0; p < posting.length; p += 2) {
          var score = posting[p + 1] * factor;
          if (!best.has(posting[p]) || best.get(posting[p]) < score) {
            best.set(posting[p], score);
          }
        }
      }
      if (total === null) {
        total = best;
      } else {
        var sum = new Map();
        total.forEach(function (value, page) {
          if (best.has(page)) {
            sum.set(page, value + best.get(page));
          }
        });
        total = sum;
      }
      if (total.size === 0) {
        return [];
      }
    }
    var ranked = Array.from(total.entries());
    ranked.sort(function (a, b) {
      return a[1] === b[1] ? a[0] - b[0] : b[1] - a[1];
    });
    return ranked.slice(0, limit).map(function (entry) {
      var page = index.pages[entry[0]];
      return { url: page.u, title: page.t, breadcrumb: page.b, score: entry[1] };
    });
  }

  var core = { VERSION: VERSION, tokens: tokens, query: query };
  if (typeof window !== 'undefined') {
    window.LabSearchCore = core;
  }
  if (typeof document === 'undefined') {
    return;
  }

  // ---- the page

  var form = document.getElementById('labSearch');
  var field = document.getElementById('labSearchInput');
  var results = document.getElementById('labSearchResults');
  var me = document.currentScript;
  if (!form || !field || !results || !me) {
    return;
  }

  var here = (me.src || '').replace(/[^\/]*$/, '');
  var indexAddress = me.getAttribute('data-index') || here + 'search-index.js';
  var root = me.getAttribute('data-root');
  if (root === null) {
    root = here;
  }

  var state = 'idle'; // idle, loading, ready, failed
  var hits = [];

  results.setAttribute('aria-live', 'polite');
  form.removeAttribute('hidden');

  function show(message) {
    results.textContent = '';
    var p = document.createElement('p');
    p.textContent = message;
    results.appendChild(p);
  }

  function safe(url) {
    return /^[A-Za-z0-9._\/-]+$/.test(url) && url.charAt(0) !== '/' && url.indexOf('..') < 0;
  }

  function render() {
    hits = [];
    var text = field.value;
    if (tokens(text).length === 0) {
      results.textContent = '';
      return;
    }
    if (state === 'loading' || state === 'idle') {
      show('Loading search\u2026');
      return;
    }
    if (state === 'failed') {
      show('The search index could not be loaded.');
      return;
    }
    var index = window.LAB_SEARCH;
    if (!index || index.v !== VERSION) {
      show('The search index is out of date: build the documentation again.');
      return;
    }
    hits = query(index, text, LIMIT).filter(function (hit) {
      return safe(hit.url);
    });
    if (hits.length === 0) {
      show('No results');
      return;
    }
    results.textContent = '';
    var list = document.createElement('ul');
    hits.forEach(function (hit) {
      var item = document.createElement('li');
      var link = document.createElement('a');
      link.setAttribute('href', root + hit.url);
      link.textContent = hit.title;
      item.appendChild(link);
      if (hit.breadcrumb) {
        var crumb = document.createElement('span');
        crumb.textContent = ' ' + hit.breadcrumb;
        item.appendChild(crumb);
      }
      list.appendChild(item);
    });
    results.appendChild(list);
  }

  function load() {
    if (state !== 'idle') {
      return;
    }
    state = 'loading';
    var script = document.createElement('script');
    script.onload = function () {
      state = 'ready';
      render();
    };
    script.onerror = function () {
      state = 'failed';
      render();
    };
    script.src = indexAddress;
    document.head.appendChild(script);
  }

  field.addEventListener('focus', load);
  field.addEventListener('input', function () {
    load();
    render();
  });
  form.addEventListener('submit', function (event) {
    event.preventDefault();
    if (hits.length > 0) {
      window.location.href = root + hits[0].url;
    }
  });
})();
