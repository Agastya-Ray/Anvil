const P = {
 web:'<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3c3 3 3 15 0 18M12 3c-3 3-3 15 0 18"/>',
 site:'<path d="M9 15l6-6M10.5 7l2-2a4.2 4.2 0 0 1 6 6l-2 2M13.500 17l-2 2a4.200 4.200 0 0 1-6-6l2-2"/>',
 code:'<path d="M8 7l-5 5 5 5M16 7l5 5-5 5"/>', linux:'<rect x="3" y="4" width="18" height="16" rx="2"/><path d="M7 9l3 3-3 3M12.500 15H17"/>',
 disk:'<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="2.500"/>', apps:'<rect x="6.500" y="2.500" width="11" height="19" rx="2.500"/><path d="M10.500 18.500h3"/>',
 file:'<path d="M12 3v12M7.500 10.500L12 15l4.500-4.500M4 20h16"/>', more:'<g fill="currentColor" stroke="none"><circle cx="12" cy="5" r="2"/><circle cx="12" cy="12" r="2"/><circle cx="12" cy="19" r="2"/></g>',
 back:'<path d="M15 5l-7 7 7 7"/>', kbd:'<rect x="2.500" y="6" width="19" height="12" rx="2"/><path d="M6 10h.01M10 10h.01M14 10h.01M18 10h.01M8 14h8"/>'};
export const icon = n => { const t = document.createElement('template'); t.innerHTML = `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.200" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${P[n]}</svg>`; return t.content.firstChild; };
export const KIND = {web:['--cobalt','App'],site:['--jamun','Website'],code:['--marigold','Code'],linux:['--leaf','Linux'],disk:['--kumkum','PC']};
export const tint = (n, c) => { n.style.setProperty('--c', `var(${c})`); if (c === '--marigold') n.style.setProperty('--on', '#17242e'); return n; };
export const size = b => b > 1e9 ? (b / 1e9).toFixed(1) + ' GB' : b > 1e6 ? Math.round(b / 1e6) + ' MB' : b ? Math.max(1, Math.round(b / 1e3)) + ' KB' : 'Empty';
