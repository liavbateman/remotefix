/* PC demo of the TV screen: fakes the Android bridge with the real remote buttons and the apps on the TiVo.
 * Keyboard: arrows + Enter = the remote's D-pad and OK, Esc = Back.
 * Simulated remote presses (each opens its editor): 0-9 = numbers, N = Netflix button, M = mic, D = DVR, P = play/pause, X = an unknown new button. */
(function () {
  const ico = (bg, txt) => 'data:image/svg+xml,' + encodeURIComponent(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 48 48"><rect width="48" height="48" rx="10" fill="${bg}"/><text x="24" y="31" font-family="Arial" font-weight="700" font-size="18" fill="#fff" text-anchor="middle">${txt}</text></svg>`);
  const APPS = [
    { pkg: 'com.stremio.one', name: 'Stremio', icon: ico('#7b5bf5', 'S') },
    { pkg: 'com.netflix.ninja', name: 'Netflix', icon: ico('#e50914', 'N') },
    { pkg: 'org.smarttube.stable', name: 'SmartTube', icon: ico('#ff0000', '▶') },
    { pkg: 'com.ottplay.ottplay', name: 'OTTplay', icon: ico('#1e88e5', 'O') },
    { pkg: 'com.google.android.youtube.tv', name: 'YouTube', icon: ico('#cc0000', 'Y') },
    { pkg: 'com.spotify.tv.android', name: 'Spotify', icon: ico('#1db954', '♪') },
    { pkg: 'com.google.android.tvlauncher', name: 'Home screen', icon: ico('#455a64', '⌂') },
  ];
  // same list as Remote.java: [code, label, group, icon]
  const BTN = [
    [8, '1', 'digits', '1'], [9, '2', 'digits', '2'], [10, '3', 'digits', '3'], [11, '4', 'digits', '4'], [12, '5', 'digits', '5'],
    [13, '6', 'digits', '6'], [14, '7', 'digits', '7'], [15, '8', 'digits', '8'], [16, '9', 'digits', '9'], [7, '0', 'digits', '0'],
    [265, 'Netflix', 'special', 'N'], [5124, 'Special shortcut', 'special', '★'], [173, 'Recordings / TiVo', 'special', '⏺'],
    [219, 'Google Assistant', 'special', '🎤'], [284, 'All apps', 'special', '▦'],
    [172, 'Channel guide', 'media', '☰'], [165, 'Info', 'media', 'ⓘ'], [85, 'Play / Pause', 'media', '⏯'], [272, 'Skip forward', 'media', '⏭'],
    [166, 'Channel +', 'media', '⌃'], [167, 'Channel −', 'media', '⌄'], [92, 'Page up', 'media', '⇞'],
    [24, 'Volume +', 'media', '🔊'], [25, 'Volume −', 'media', '🔉'], [164, 'Mute', 'media', '🔇'],
    [19, 'Up', 'nav', '▲'], [20, 'Down', 'nav', '▼'], [21, 'Left', 'nav', '◀'], [22, 'Right', 'nav', '▶'],
    [23, 'OK', 'nav', '●'], [4, 'Back', 'nav', '↩'], [3, 'Home', 'nav', '⌂'],
  ];
  const PROTECTED = [19, 20, 21, 22, 23, 66, 4, 3];
  // starts like the real TV right now: numbers blocked, Netflix → Stremio, these buttons already pressed once
  const db = { rules: { 265: 'app:com.stremio.one', 7: 'block', 8: 'block', 9: 'block', 10: 'block', 11: 'block', 12: 'block', 13: 'block', 14: 'block', 15: 'block', 16: 'block' },
    redirects: {}, seen: [22, 4, 173, 272, 5124, 23, 3, 10, 9, 8, 11, 12, 13, 16, 14, 15, 85, 20, 19], extra: [] };
  const name = (pkg) => (APPS.find((a) => a.pkg === pkg) || { name: pkg }).name;

  window.Android = {
    state: () => JSON.stringify({
      serviceOn: true,
      paused: !!db.paused,
      lang: db.lang || '',
      logsOk: !db.noLogs,
      keys: [...BTN, ...db.extra].map(([code, label, group, icon]) => ({
        code, label, group, icon, rule: PROTECTED.includes(code) ? null : db.rules[code] || null,
        seen: db.seen.includes(code), protected: PROTECTED.includes(code), system: false,
      })),
      redirects: Object.entries(db.redirects).map(([from, to]) => ({ from, fromName: name(from), to, toName: name(to) })),
    }),
    apps: () => JSON.stringify(APPS),
    setRule: (codes, rule) => { for (const c of JSON.parse(codes)) if (!PROTECTED.includes(c)) { if (rule) db.rules[c] = rule; else delete db.rules[c]; } },
    setRedirect: (from, to) => { if (to) db.redirects[from] = to; else delete db.redirects[from]; },
    setPaused: (on) => { db.paused = on; },
    setLang: (l) => { db.lang = l; },
    version: () => '15.0 (demo)',
    openApp: (pkg) => { window.__opened = pkg; },
    openAccessibility: () => alert('On the TV this opens the Accessibility settings'),
  };

  // simulated remote presses while "learning"
  const KEYS = { n: 265, ArrowLeft: 21, ArrowRight: 22, ArrowUp: 19, ArrowDown: 20, 0: 7, 1: 8, 2: 9, 3: 10, 4: 11, 5: 12, 6: 13, 7: 14, 8: 15, 9: 16, d: 173, p: 85, m: 219, x: 999 };
  addEventListener('keydown', (e) => {
    const code = KEYS[e.key.length > 1 ? e.key : e.key.toLowerCase()];
    if (code == null) return;
    if (code === 999 && !db.extra.length) db.extra.push([999, 'PROG_RED', 'other', '•']);
    if (!db.seen.includes(code)) db.seen.unshift(code);
    window.onRemoteKey(code);
  });
})();
