/*
 * SmartCampus — code commun à toutes les pages.
 * Règle : les données venant du serveur sont toujours insérées comme texte (textContent), jamais en HTML.
 */
'use strict';

const SC = (() => {
  const TOKEN_KEY = 'smartcampus.token';
  let session = null;
  const USER_KEY = 'smartcampus.user';

  // ---------------------------------------------------------------- jeton de session
  function token() {
    try { return sessionStorage.getItem(TOKEN_KEY); } catch { return null; }
  }
  function setToken(value) {
    try {
      if (value) sessionStorage.setItem(TOKEN_KEY, value); else sessionStorage.removeItem(TOKEN_KEY);
      sessionStorage.removeItem(USER_KEY);
    } catch { /* stockage indisponible : la session ne survivra pas au rechargement */ }
  }
  /** Dernier utilisateur connu : l'en-tête se dessine sans attendre le serveur. Les droits restent vérifiés par le serveur. */
  function utilisateur() {
    try { return JSON.parse(sessionStorage.getItem(USER_KEY)); } catch { return null; }
  }
  function setUtilisateur(user) {
    try { sessionStorage.setItem(USER_KEY, JSON.stringify(user)); } catch { /* sans importance */ }
  }

  // ---------------------------------------------------------------- appels API
  class ApiError extends Error {
    constructor(status, message) { super(message); this.status = status; }
  }

  async function api(path, { method = 'GET', body, raw = false } = {}) {
    const headers = {};
    const t = token();
    if (t) headers.Authorization = 'Bearer ' + t;
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    let res;
    try {
      res = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
    } catch {
      throw new ApiError(0, 'Serveur injoignable. Vérifiez votre connexion puis réessayez.');
    }
    if (res.status === 401 && !path.startsWith('/api/login')) {
      setToken(null);
      session = null;
      document.dispatchEvent(new CustomEvent('sc:logout'));
      location.replace('index.html?expire=1');
      throw new ApiError(401, 'Session expirée.');
    }
    if (raw) {
      if (!res.ok) throw new ApiError(res.status, await lireErreur(res));
      return res;
    }
    if (res.status === 204) return null;
    if (!res.ok) throw new ApiError(res.status, await lireErreur(res));
    const text = await res.text();
    return text ? JSON.parse(text) : null;
  }

  async function lireErreur(res) {
    try {
      const data = await res.json();
      if (data && typeof data.error === 'string') return data.error;
    } catch { /* corps vide ou non JSON */ }
    return 'Erreur ' + res.status + '. Réessayez dans un instant.';
  }

  // ---------------------------------------------------------------- DOM
  /** el('button', {class: 'btn', onclick: f}, 'Texte', autreNoeud) */
  function el(tag, attrs, ...children) {
    const node = document.createElement(tag);
    for (const [key, value] of Object.entries(attrs || {})) {
      if (value === null || value === undefined || value === false) continue;
      if (key === 'class') node.className = value;
      else if (key === 'text') node.textContent = value;
      else if (key.startsWith('on') && typeof value === 'function') node.addEventListener(key.slice(2), value);
      else if (key === 'dataset') Object.assign(node.dataset, value);
      else node.setAttribute(key, value === true ? '' : String(value));
    }
    for (const child of children.flat(Infinity)) {
      if (child === null || child === undefined || child === false) continue;
      node.append(child instanceof Node ? child : document.createTextNode(String(child)));
    }
    return node;
  }

  function $(selector, root = document) { return root.querySelector(selector); }

  /** Tableau dans son conteneur défilant. Chaque cellule reçoit le titre de sa colonne pour l'affichage téléphone. */
  function tableau(thead, tbody) {
    const titres = [...thead.querySelectorAll('th')].map(th => th.textContent);
    tbody.querySelectorAll('tr').forEach(tr => [...tr.children].forEach((td, i) => { if (titres[i]) td.dataset.l = titres[i]; }));
    return el('div', { class: 'table-wrap' }, el('table', { class: 'stack-table' }, thead, tbody));
  }

  // ---------------------------------------------------------------- mouvement
  // Court (100 à 260 ms) et utile : montrer ce qui a bougé, ce qui est arrivé, ce qui est parti.
  const calme = matchMedia('(prefers-reduced-motion: reduce)');
  const EASE = 'cubic-bezier(.23, 1, .32, 1)';

  /**
   * Exécute changer() puis anime la différence entre les éléments [data-cle] d'avant et d'après :
   * ceux qui restent glissent à leur nouvelle place, les nouveaux reçoivent la classe « arrive », les autres s'effacent.
   * Renvoie false si rien n'est commun aux deux affichages.
   */
  function glisser(zone, changer) {
    if (calme.matches || !zone.offsetParent && getComputedStyle(zone).position !== 'fixed') { changer(); return false; }
    const avant = new Map([...zone.querySelectorAll('[data-cle]')].map(n =>
      [n.dataset.cle, { n, r: n.getBoundingClientRect(), left: n.style.left, width: n.style.width }]));
    changer();
    if (!avant.size) return false;
    const apres = [...zone.querySelectorAll('[data-cle]')].map(n => ({ n, r: n.getBoundingClientRect(), a: avant.get(n.dataset.cle) }));
    const communs = apres.some(x => x.a);
    if (!communs && apres.length) return false;
    const visible = r => r.bottom > 0 && r.top < innerHeight;
    const cles = new Set(apres.map(x => x.n.dataset.cle));
    const partants = [...avant.values()].filter(({ n, r }) => !cles.has(n.dataset.cle) && n.matches('.resa, .room, .stock-row, .toast') && visible(r));
    const delay = partants.length ? 80 : 0; // ce qui part s'efface d'abord, le reste se resserre ensuite
    apres.forEach(({ n, r, a }) => {
      if (!a) { jouer(n, 'arrive'); return; }
      if (n.style.width) { // bloc ou jauge posé en % : il glisse sur son axe
        if (a.width !== n.style.width || a.left !== n.style.left) {
          n.animate([{ left: a.left, width: a.width }, { left: n.style.left, width: n.style.width }], { duration: 260, easing: EASE });
        }
        return;
      }
      const dy = a.r.top - r.top;
      if (dy && (visible(r) || visible(a.r))) n.animate([{ transform: 'translateY(' + dy + 'px)' }, { transform: 'none' }], { duration: 240, delay, fill: 'backwards', easing: EASE });
    });
    const cadre = zone.getBoundingClientRect();
    partants.forEach(({ n, r }) => {
      if (getComputedStyle(zone).position === 'static') zone.style.position = 'relative';
      delete n.dataset.cle;
      n.inert = true;
      n.setAttribute('aria-hidden', 'true');
      n.classList.add('part');
      Object.assign(n.style, { top: (r.top - cadre.top) + 'px', left: (r.left - cadre.left) + 'px', width: r.width + 'px', height: r.height + 'px' });
      zone.append(n);
      n.animate([{ opacity: 1 }, { opacity: 0, transform: 'scale(.98)' }], { duration: 120, easing: 'ease-out', fill: 'forwards' })
        .finished.finally(() => n.remove());
    });
    return communs;
  }

  /** Pose une classe d'animation, retirée à la fin pour qu'elle ne rejoue pas quand on revient sur l'onglet. */
  function jouer(n, classe) {
    n.classList.add(classe);
    n.addEventListener('animationend', e => { if (e.target === n) n.classList.remove(classe); });
  }

  /** Affiche un contenu chargé. sens : 1 ou -1 quand on avance ou recule (semaine suivante, précédente). */
  function remplir(zone, contenu, sens) {
    const noeuds = [contenu].flat(Infinity).filter(Boolean);
    delete zone.dataset.attente;
    zone.removeAttribute('aria-busy');
    if (sens) zone.replaceChildren(...noeuds);
    else if (glisser(zone, () => zone.replaceChildren(...noeuds))) return;
    const classe = sens ? (sens > 0 ? 'avance' : 'recule') : 'entre';
    noeuds.forEach(n => jouer(n, classe));
  }

  /** Bouton occupé pendant l'action : bloqué, avec un indicateur si l'attente dure. */
  async function occupe(bouton, action) {
    bouton.disabled = true;
    bouton.dataset.attente = '';
    try { return await action(); } finally {
      bouton.disabled = false;
      delete bouton.dataset.attente;
    }
  }

  /** Change le texte d'un bouton : l'ancien sort vers le haut, le nouveau entre par le bas. */
  function libelle(bouton, texte) {
    const nouveau = el('span', { class: 'libelle' }, texte);
    const ancien = el('span', { class: 'libelle sort', 'aria-hidden': 'true' }, bouton.textContent);
    bouton.replaceChildren(nouveau, ancien);
    if (calme.matches) { ancien.remove(); return; }
    ancien.addEventListener('animationend', () => ancien.remove());
  }

  /** Affiche une erreur dans une zone .alert ; si elle y était déjà, une secousse montre que l'essai a bien été pris en compte. */
  function signaler(zone, texte) {
    const deja = !zone.classList.contains('hidden');
    zone.textContent = texte;
    zone.classList.remove('hidden');
    if (deja && !calme.matches) zone.animate({ transform: ['none', 'translateX(-5px)', 'translateX(4px)', 'translateX(-2px)', 'none'] }, { duration: 260, easing: 'ease-out' });
  }

  /** Petit rebond d'un compteur qui vient de changer. */
  function sursaut(node) {
    if (!calme.matches) node.animate({ transform: ['scale(1.25)', 'none'] }, { duration: 240, easing: EASE });
  }

  /** Remplace le contenu par un état : 'loading', 'empty' ou 'error'. Un contenu déjà affiché reste en place, estompé, pendant le rechargement. */
  function etat(container, kind, titre, detail) {
    if (kind === 'loading') {
      if (container.firstElementChild && !container.querySelector(':scope > .skeleton')) {
        container.dataset.attente = '';
        container.setAttribute('aria-busy', 'true');
        return;
      }
      container.replaceChildren(el('div', { class: 'skeleton', role: 'status' },
        el('span', { class: 'sr-only' }, titre), el('i'), el('i'), el('i'), el('i')));
      return;
    }
    remplir(container, el('div', { class: 'state' + (kind === 'error' ? ' error' : ''), role: kind === 'error' ? 'alert' : 'status' },
      el('strong', {}, titre),
      detail ? el('span', {}, detail) : null));
  }

  // ---------------------------------------------------------------- formats
  const JOURS = ['dimanche', 'lundi', 'mardi', 'mercredi', 'jeudi', 'vendredi', 'samedi'];
  const MOIS = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];
  const MOIS_COURT = ['janv.', 'févr.', 'mars', 'avr.', 'mai', 'juin', 'juil.', 'août', 'sept.', 'oct.', 'nov.', 'déc.'];

  /** « 2026-12-01T10:00:00 » (heure locale du serveur, sans fuseau) → Date locale. */
  function date(iso) { return new Date(iso.length <= 10 ? iso + 'T00:00' : iso); }
  const pad = n => String(n).padStart(2, '0');
  function heure(d) { return pad(d.getHours()) + ':' + pad(d.getMinutes()); }
  function jour(d) { return JOURS[d.getDay()] + ' ' + d.getDate() + ' ' + MOIS[d.getMonth()]; }
  function creneau(debutIso, finIso) {
    const a = date(debutIso), b = date(finIso);
    return jour(a) + ', ' + heure(a) + ' – ' + heure(b);
  }
  function isoJour(d) { return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()); }
  /** Début et fin affichés sur les plannings (heures entières). */
  const PLAGE = { debut: 8, fin: 20 };
  /** Position d'une heure sur la plage affichée, en % (0 à 100). */
  function position(d, jourIso) {
    const h = isoJour(d) < jourIso ? 0 : isoJour(d) > jourIso ? 24 : d.getHours() + d.getMinutes() / 60;
    return Math.max(0, Math.min(100, (h - PLAGE.debut) / (PLAGE.fin - PLAGE.debut) * 100));
  }
  function isoLocal(d) { return isoJour(d) + 'T' + heure(d); }
  function depuis(iso) {
    const diff = (Date.now() - date(iso).getTime()) / 60000;
    if (diff < 1) return "à l'instant";
    if (diff < 60) return 'il y a ' + Math.round(diff) + ' min';
    if (diff < 60 * 24) return 'il y a ' + Math.round(diff / 60) + ' h';
    return jour(date(iso));
  }

  const STATUTS = {
    EN_ATTENTE: { label: 'En attente', cls: 'warn' },
    CONFIRMEE: { label: 'Confirmée', cls: 'ok' },
    REFUSEE: { label: 'Refusée', cls: 'danger' },
    ANNULEE: { label: 'Annulée', cls: 'muted' },
  };
  const TYPES_SALLE = { SALLE_COURS: 'Salle de cours', SALLE_INFO: 'Salle informatique', AMPHI: 'Amphi' };
  const CATEGORIES_EQUIPEMENT = {
    AUDIOVISUEL: 'Audiovisuel',
    MOBILIER: 'Mobilier',
    INFORMATIQUE: 'Informatique',
    LABORATOIRE: 'Laboratoire',
    AUTRE: 'Autre',
  };
  const TYPES_RESA = { COURS: 'Cours', EVENEMENT: 'Événement' };
  const ROLES = { STUDENT: 'Étudiant', PROFESSOR: 'Professeur', ADMIN: 'Administrateur' };

  function pill(statut) {
    const s = STATUTS[statut] || { label: statut, cls: 'muted' };
    return el('span', { class: 'pill ' + s.cls }, s.label);
  }

  // ---------------------------------------------------------------- messages éphémères
  let numeroToast = 0;
  function toast(message, kind) {
    let zone = $('.toasts');
    if (!zone) {
      zone = el('div', { class: 'toasts', role: 'status', 'aria-live': 'polite' });
      document.body.append(zone);
    }
    const t = el('div', { class: 'toast' + (kind === 'error' ? ' error' : ''), dataset: { cle: 't' + (++numeroToast) } }, message);
    glisser(zone, () => zone.append(t));
    setTimeout(() => glisser(zone, () => t.remove()), kind === 'error' ? 7000 : 4500);
  }

  // ---------------------------------------------------------------- boîte de dialogue
  /**
   * Ouvre une boîte de dialogue. options : titre, texte, contenu (nœud), bouton, danger, onConfirm(form)
   * info : boîte de simple lecture, un seul bouton. onConfirm peut lever une erreur : elle s'affiche dans la boîte, qui reste ouverte.
   */
  function dialogue({ titre, texte, contenu, bouton = 'Confirmer', danger = false, info = false, onConfirm }) {
    return new Promise(resolve => {
      const erreur = el('div', { class: 'alert alert-error hidden', role: 'alert' });
      const valider = el('button', { class: 'btn ' + (danger ? 'btn-danger solid' : info ? '' : 'btn-primary'), type: 'submit' }, bouton);
      const form = el('form', { method: 'dialog' },
        el('div', { class: 'dialog-head' }, el('h2', {}, titre), texte ? el('p', { class: 'muted small' }, texte) : null),
        el('div', { class: 'dialog-body' }, contenu || null, erreur),
        el('div', { class: 'dialog-foot' },
          info ? null : el('button', { class: 'btn', type: 'button', onclick: () => fermer(false) }, 'Annuler'),
          valider));
      const dlg = el('dialog', { 'aria-label': titre }, form);
      let resultat = false;
      function fermer(valeur) { resultat = valeur; dlg.close(); }
      dlg.addEventListener('close', () => {
        resolve(resultat);
        // la feuille de style anime la fermeture : on retire la boîte quand c'est fini
        Promise.allSettled(dlg.getAnimations().map(a => a.finished)).then(() => dlg.remove());
      });
      form.addEventListener('submit', async e => {
        e.preventDefault();
        try {
          const r = onConfirm ? await occupe(valider, () => onConfirm(form)) : true;
          fermer(r === undefined ? true : r);
        } catch (err) {
          signaler(erreur, err.message);
        }
      });
      document.body.append(dlg);
      dlg.showModal();
      const premier = form.querySelector('.dialog-body input, .dialog-body textarea, .dialog-body select');
      if (premier) premier.focus();
    });
  }

  // ---------------------------------------------------------------- en-tête et navigation
  const PAGES = [
    { href: 'salles.html', label: 'Réserver une salle', roles: ['STUDENT', 'PROFESSOR'] },
    { href: 'salles.html', label: 'Salles', roles: ['ADMIN'] },
    { href: 'equipements.html', label: 'Équipements', roles: ['STUDENT', 'PROFESSOR', 'ADMIN'] },
    { href: 'reservations.html', label: 'Mes réservations', roles: ['STUDENT', 'PROFESSOR'] },
    { href: 'emploi-du-temps.html', label: 'Emploi du temps', roles: ['STUDENT', 'PROFESSOR', 'ADMIN'] },
    { href: 'admin.html', label: 'Administration', roles: ['ADMIN'] },
    { href: 'tableau-de-bord.html', label: 'Tableau de bord', roles: ['ADMIN'] },
  ];

  const ICON_BELL = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9"/><path d="M10.3 21a1.94 1.94 0 0 0 3.4 0"/></svg>';
  const ICON_CHEVRON = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m6 9 6 6 6-6"/></svg>';

  /** Crée un nœud à partir d'un SVG statique interne (jamais de données utilisateur). */
  function svgIcon(markup) {
    const t = document.createElement('template');
    t.innerHTML = markup;
    return t.content.firstElementChild;
  }

  /**
   * À appeler en premier sur chaque page connectée. Vérifie le jeton, dessine l'en-tête,
   * branche les notifications. roles : rôles autorisés sur la page (sinon message d'accès refusé).
   */
  async function init(pageHref, roles) {
    if (!token()) { location.replace('index.html'); return null; }
    let user = utilisateur();
    if (user) {
      // Déjà connu : la page s'affiche tout de suite, le serveur confirme ensuite (401 : retour à la connexion)
      const connu = JSON.stringify(user);
      api('/api/me').then(frais => {
        if (JSON.stringify(frais) !== connu) { setUtilisateur(frais); location.reload(); }
      }).catch(() => { /* chaque zone de la page affiche sa propre erreur */ });
    } else {
      try {
        user = await api('/api/me');
      } catch (e) {
        etat($('main'), 'error', 'Impossible de charger votre session.', e.message);
        return null;
      }
      setUtilisateur(user);
    }
    dessinerEntete(user, pageHref);
    notifications.demarrer();
    if (roles && !roles.includes(user.role)) {
      $('main').replaceChildren(el('div', { class: 'card' },
        el('div', { class: 'state' }, el('strong', {}, 'Cette page est réservée à un autre rôle.'),
          el('a', { href: 'salles.html' }, 'Retour aux salles'))));
      return null;
    }
    session = { user, pageHref };
    document.dispatchEvent(new CustomEvent('sc:auth', { detail: session }));
    return user;
  }

  function dessinerEntete(user, pageHref) {
    const nav = el('nav', { class: 'nav', 'aria-label': 'Navigation principale' },
      PAGES.filter(p => p.roles.includes(user.role)).map(p =>
        el('a', { href: p.href, 'aria-current': p.href === pageHref ? 'page' : null }, p.label)));
    const cloche = el('button', { class: 'icon-btn', type: 'button', 'aria-label': 'Notifications', 'aria-expanded': 'false', 'aria-controls': 'notif-panel' });
    cloche.innerHTML = ICON_BELL; // icône statique, aucune donnée
    const badge = el('span', { class: 'badge-count hidden', 'aria-hidden': 'true' });
    cloche.append(badge);
    const nom = user.role === 'ADMIN' ? ROLES.ADMIN : ([user.prenom, user.nom].filter(Boolean).join(' ') || user.email);
    const menu = el('div', { class: 'account-menu', id: 'account-menu', popover: 'auto' },
      el('div', { class: 'account-id' }, el('strong', {}, nom),
        user.role === 'ADMIN' ? null : el('span', {}, ROLES[user.role] + (user.groupe ? ' · ' + user.groupe : '')),
        el('span', {}, user.email)),
      el('button', { type: 'button', onclick: () => { menu.hidePopover(); changerMotDePasse(user); } }, 'Changer mon mot de passe'),
      el('button', { type: 'button', onclick: deconnexion }, 'Se déconnecter'));
    const header = el('header', { class: 'topbar' },
      el('div', { class: 'topbar-inner' },
        el('a', { class: 'brand', href: user.role === 'ADMIN' ? 'admin.html' : 'salles.html' },
          el('img', { src: 'img/logo.svg', alt: '' }), 'SmartCampus'),
        nav,
        el('div', { class: 'user-zone' }, cloche,
          el('button', { class: 'account', type: 'button', popovertarget: 'account-menu', 'aria-label': 'Mon compte, ' + nom },
            el('span', {}, nom), svgIcon(ICON_CHEVRON)))),
      menu);
    document.body.prepend(header);
    const actif = nav.querySelector('[aria-current]');
    if (actif) nav.scrollLeft = actif.offsetLeft - nav.offsetLeft - 16; // visible sur téléphone
    notifications.attacher(cloche, badge, header);
  }

  /** Message d'erreur, ou null si le nouveau mot de passe convient. Le serveur revérifie. */
  function verifierNouveau(mdp, repete) {
    if (mdp.length < 8 || mdp.length > 128) return 'Le mot de passe doit faire entre 8 et 128 caractères.';
    if (mdp !== repete) return 'Les deux mots de passe sont différents.';
    return null;
  }

  async function changerMotDePasse(user) {
    const champ = (nom, label, autocomplete) => el('div', { class: 'field' }, el('label', { for: 'cmp-' + nom }, label),
      el('input', { id: 'cmp-' + nom, name: nom, type: 'password', autocomplete, required: true }));
    const ok = await dialogue({
      titre: 'Changer mon mot de passe',
      texte: '8 caractères minimum. Vos autres appareils seront déconnectés.',
      contenu: el('div', { class: 'stack-fields' },
        el('input', { class: 'hidden', type: 'text', name: 'username', autocomplete: 'username', value: user.email, tabindex: '-1' }),
        champ('actuel', 'Mot de passe actuel', 'current-password'),
        champ('nouveau', 'Nouveau mot de passe', 'new-password'),
        champ('repete', 'Répétez le nouveau mot de passe', 'new-password')),
      bouton: 'Changer',
      onConfirm: async form => {
        const erreur = form.actuel.value ? verifierNouveau(form.nouveau.value, form.repete.value) : 'Indiquez votre mot de passe actuel.';
        if (erreur) throw new Error(erreur);
        await api('/api/mot-de-passe/changement', { method: 'POST', body: { actuel: form.actuel.value, nouveau: form.nouveau.value } });
      },
    });
    if (ok) toast('Mot de passe modifié.');
  }

  async function deconnexion() {
    try { await api('/api/logout', { method: 'POST' }); } catch { /* le jeton est retiré quoi qu'il arrive */ }
    notifications.arreter();
    session = null;
    document.dispatchEvent(new CustomEvent('sc:logout'));
    setToken(null);
    location.replace('index.html');
  }

  // ---------------------------------------------------------------- notifications (NT-06, NT-07)
  const notifications = (() => {
    let liste = [];
    let cloche, badge, panneau, ul, etatLive;
    let client = null;

    function attacher(btn, badgeEl, header) {
      cloche = btn; badge = badgeEl;
      ul = el('ul', { class: 'notif-list' });
      etatLive = el('span', { class: 'notif-live', title: 'Réception en temps réel' }, 'Hors ligne');
      panneau = el('div', { class: 'notif-panel hidden', id: 'notif-panel', role: 'region', 'aria-label': 'Notifications' },
        el('div', { class: 'notif-head' },
          el('div', {}, el('h2', {}, 'Notifications'), etatLive),
          el('button', { class: 'btn btn-ghost btn-sm', type: 'button', onclick: toutLu }, 'Tout marquer comme lu')),
        ul);
      header.append(panneau);
      cloche.addEventListener('click', basculer);
      document.addEventListener('keydown', e => { if (e.key === 'Escape') fermer(); });
      document.addEventListener('click', e => {
        if (!panneau.classList.contains('hidden') && !panneau.contains(e.target) && !cloche.contains(e.target)) fermer();
      });
    }

    function basculer() {
      const ouvert = panneau.classList.toggle('hidden') === false;
      cloche.setAttribute('aria-expanded', String(ouvert));
    }
    function fermer() {
      if (panneau && !panneau.classList.contains('hidden')) {
        panneau.classList.add('hidden');
        cloche.setAttribute('aria-expanded', 'false');
      }
    }

    function majBadge() {
      const nonLues = liste.filter(n => !n.lu).length;
      const texte = nonLues > 9 ? '9+' : String(nonLues);
      const change = badge.textContent !== texte;
      badge.textContent = texte;
      badge.classList.toggle('hidden', nonLues === 0);
      if (change && nonLues) sursaut(badge);
      cloche.setAttribute('aria-label', nonLues ? 'Notifications, ' + nonLues + ' non lue(s)' : 'Notifications');
    }

    function dessiner() {
      majBadge();
      if (!liste.length) {
        ul.replaceChildren(el('li', { class: 'notif-empty' }, 'Aucune notification pour le moment.'));
        return;
      }
      remplir(ul, liste.map(n => el('li', { dataset: { cle: 'n' + n.id } },
        el('button', { class: 'notif-item' + (n.lu ? '' : ' unread'), type: 'button', onclick: e => marquerLue(n, e.currentTarget) },
          el('span', { class: 'msg' }, n.message),
          el('span', { class: 'when' }, depuis(n.createdAt))))));
    }

    async function charger() {
      try {
        liste = await api('/api/notifications/me');
        dessiner();
      } catch (e) {
        ul.replaceChildren(el('li', { class: 'notif-empty' }, 'Notifications indisponibles : ' + e.message));
      }
    }

    async function marquerLue(n, bouton) {
      if (n.lu) return;
      try {
        await api('/api/notifications/' + n.id + '/lu', { method: 'POST' });
        n.lu = true;
        bouton.classList.remove('unread');
        majBadge();
      } catch (e) { toast(e.message, 'error'); }
    }

    async function toutLu() {
      try {
        await api('/api/notifications/me/tout-lu', { method: 'POST' });
        liste.forEach(n => { n.lu = true; });
        ul.querySelectorAll('.unread').forEach(b => b.classList.remove('unread'));
        majBadge();
      } catch (e) { toast(e.message, 'error'); }
    }

    function sonner() {
      if (calme.matches) return;
      cloche.firstElementChild.animate({ transform: ['none', 'rotate(14deg)', 'rotate(-11deg)', 'rotate(7deg)', 'rotate(-3deg)', 'none'] }, { duration: 600, easing: 'ease-out' });
    }

    function connecterTempsReel() {
      if (!window.StompJs) return; // bibliothèque non chargée (hors ligne) : la liste reste consultable
      const scheme = location.protocol === 'https:' ? 'wss://' : 'ws://';
      client = new window.StompJs.Client({
        brokerURL: scheme + location.host + '/ws',
        connectHeaders: { Authorization: 'Bearer ' + token() },
        reconnectDelay: 5000,
        onConnect: () => {
          etatLive.textContent = 'En direct';
          etatLive.classList.add('on');
          client.subscribe('/user/queue/notifications', frame => {
            let n;
            try { n = JSON.parse(frame.body); } catch { return; }
            liste.unshift(n);
            liste = liste.slice(0, 50);
            dessiner();
            sonner();
            toast(n.message);
            document.dispatchEvent(new CustomEvent('sc:notification', { detail: n }));
          });
        },
        onWebSocketClose: () => { etatLive.textContent = 'Hors ligne'; etatLive.classList.remove('on'); },
        onStompError: () => { etatLive.textContent = 'Hors ligne'; etatLive.classList.remove('on'); },
      });
      client.activate();
    }

    return {
      attacher,
      demarrer() {
        charger();
        // la bibliothèque temps réel est chargée en différé : elle est prête quand la page est analysée
        if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', connecterTempsReel); else connecterTempsReel();
      },
      arreter() { if (client) client.deactivate(); },
    };
  })();

  return { api, ApiError, token, setToken, setUtilisateur, el, $, tableau, svgIcon, etat, remplir, occupe, libelle, signaler, sursaut, toast, dialogue, verifierNouveau, init, sessionCourante: () => session, pill, date, heure, jour, creneau, isoJour, isoLocal, PLAGE, position, STATUTS, TYPES_SALLE, CATEGORIES_EQUIPEMENT, TYPES_RESA, ROLES, MOIS_COURT };
})();
