/*
 * SmartCampus — code commun à toutes les pages.
 * Règle : les données venant du serveur sont toujours insérées comme texte (textContent), jamais en HTML.
 */
'use strict';

const SC = (() => {
  const TOKEN_KEY = 'smartcampus.token';

  // ---------------------------------------------------------------- jeton de session
  function token() {
    try { return sessionStorage.getItem(TOKEN_KEY); } catch { return null; }
  }
  function setToken(value) {
    try {
      if (value) sessionStorage.setItem(TOKEN_KEY, value); else sessionStorage.removeItem(TOKEN_KEY);
    } catch { /* stockage indisponible : la session ne survivra pas au rechargement */ }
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

  /** Remplace le contenu par un état : 'loading', 'empty' ou 'error'. */
  function etat(container, kind, titre, detail) {
    container.replaceChildren(el('div', { class: 'state ' + (kind === 'error' ? 'error' : ''), role: kind === 'error' ? 'alert' : 'status' },
      el('strong', { class: kind === 'loading' ? 'loading' : '' }, titre),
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
  function toast(message, kind) {
    let zone = $('.toasts');
    if (!zone) {
      zone = el('div', { class: 'toasts', role: 'status', 'aria-live': 'polite' });
      document.body.append(zone);
    }
    const t = el('div', { class: 'toast' + (kind === 'error' ? ' error' : '') }, message);
    zone.append(t);
    setTimeout(() => t.remove(), kind === 'error' ? 7000 : 4500);
  }

  // ---------------------------------------------------------------- boîte de dialogue
  /**
   * Ouvre une boîte de dialogue. options : titre, texte, contenu (nœud), bouton, danger, onConfirm(form)
   * onConfirm peut lever une erreur : elle s'affiche dans la boîte, qui reste ouverte.
   */
  function dialogue({ titre, texte, contenu, bouton = 'Confirmer', danger = false, onConfirm }) {
    return new Promise(resolve => {
      const erreur = el('div', { class: 'alert alert-error hidden', role: 'alert' });
      const valider = el('button', { class: 'btn ' + (danger ? 'btn-danger solid' : 'btn-primary'), type: 'submit' }, bouton);
      const form = el('form', { method: 'dialog' },
        el('div', { class: 'dialog-head' }, el('h2', {}, titre), texte ? el('p', { class: 'muted small' }, texte) : null),
        el('div', { class: 'dialog-body' }, contenu || null, erreur),
        el('div', { class: 'dialog-foot' },
          el('button', { class: 'btn', type: 'button', onclick: () => fermer(false) }, 'Annuler'),
          valider));
      const dlg = el('dialog', { 'aria-label': titre }, form);
      let resultat = false;
      function fermer(valeur) { resultat = valeur; dlg.close(); }
      dlg.addEventListener('close', () => { dlg.remove(); resolve(resultat); });
      form.addEventListener('submit', async e => {
        e.preventDefault();
        erreur.classList.add('hidden');
        valider.disabled = true;
        try {
          const r = onConfirm ? await onConfirm(form) : true;
          fermer(r === undefined ? true : r);
        } catch (err) {
          erreur.textContent = err.message;
          erreur.classList.remove('hidden');
        } finally {
          valider.disabled = false;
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
  const ICON_BRAND = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M22 10 12 5 2 10l10 5 10-5z"/><path d="M6 12v5c0 1.66 2.69 3 6 3s6-1.34 6-3v-5"/></svg>';
  const ICON_KEY = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="7.5" cy="15.5" r="5.5"/><path d="m21 2-9.6 9.6"/><path d="m15.5 7.5 3 3L22 7l-3-3"/></svg>';
  const ICON_LOGOUT = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/></svg>';

  /** Crée un nœud à partir d'un SVG statique interne (jamais de données utilisateur). */
  function svgIcon(markup) {
    const t = document.createElement('template');
    t.innerHTML = markup;
    return t.content.firstElementChild;
  }

  function initiales(nom, role) {
    const parts = String(nom || '').trim().split(/\s+/).filter(Boolean);
    if (!parts.length) return role === 'ADMIN' ? 'AD' : 'SC';
    if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
    return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
  }

  /**
   * À appeler en premier sur chaque page connectée. Vérifie le jeton, dessine l'en-tête,
   * branche les notifications. roles : rôles autorisés sur la page (sinon message d'accès refusé).
   */
  async function init(pageHref, roles) {
    if (!token()) { location.replace('index.html'); return null; }
    let user;
    try {
      user = await api('/api/me');
    } catch (e) {
      etat($('main'), 'error', 'Impossible de charger votre session.', e.message);
      return null;
    }
    dessinerEntete(user, pageHref);
    notifications.demarrer();
    if (roles && !roles.includes(user.role)) {
      $('main').replaceChildren(el('div', { class: 'card' },
        el('div', { class: 'state' }, el('strong', {}, 'Cette page est réservée à un autre rôle.'),
          el('a', { href: 'salles.html' }, 'Retour aux salles'))));
      return null;
    }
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
    const nom = user.role === 'ADMIN' ? '' : ([user.prenom, user.nom].filter(Boolean).join(' ') || user.email);
    const brandMark = el('span', { class: 'brand-mark' }, svgIcon(ICON_BRAND));
    const logoutBtn = el('button', { class: 'btn-logout', type: 'button', onclick: deconnexion, 'aria-label': 'Déconnexion' },
      svgIcon(ICON_LOGOUT), el('span', {}, 'Déconnexion'));
    const header = el('header', { class: 'topbar' },
      el('div', { class: 'topbar-inner' },
        el('a', { class: 'brand', href: user.role === 'ADMIN' ? 'admin.html' : 'salles.html' },
          brandMark,
          el('span', { class: 'brand-text' }, el('strong', {}, 'SmartCampus'), el('span', {}, 'ENSA Khouribga'))),
        nav,
        el('div', { class: 'user-zone' },
          cloche,
          el('div', { class: 'user-profile' },
            el('div', { class: 'user-avatar', 'aria-hidden': 'true' }, initiales(nom, user.role)),
            el('div', { class: 'user-chip' },
              nom ? el('strong', {}, nom) : el('strong', {}, ROLES[user.role]),
              nom ? el('span', {}, ROLES[user.role] + (user.groupe ? ' · ' + user.groupe : '')) : el('span', {}, 'ENSA Khouribga'))),
          el('button', { class: 'icon-btn', type: 'button', 'aria-label': 'Changer mon mot de passe', title: 'Changer mon mot de passe', onclick: () => changerMotDePasse(user) }, svgIcon(ICON_KEY)),
          logoutBtn)));
    document.body.prepend(header);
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

    function dessiner() {
      const nonLues = liste.filter(n => !n.lu).length;
      badge.textContent = nonLues > 9 ? '9+' : String(nonLues);
      badge.classList.toggle('hidden', nonLues === 0);
      cloche.setAttribute('aria-label', nonLues ? 'Notifications, ' + nonLues + ' non lue(s)' : 'Notifications');
      if (!liste.length) {
        ul.replaceChildren(el('li', { class: 'notif-empty' }, 'Aucune notification pour le moment.'));
        return;
      }
      ul.replaceChildren(...liste.map(n => el('li', {},
        el('button', { class: 'notif-item' + (n.lu ? '' : ' unread'), type: 'button', onclick: () => marquerLue(n) },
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

    async function marquerLue(n) {
      if (n.lu) return;
      try {
        await api('/api/notifications/' + n.id + '/lu', { method: 'POST' });
        n.lu = true;
        dessiner();
      } catch (e) { toast(e.message, 'error'); }
    }

    async function toutLu() {
      try {
        await api('/api/notifications/me/tout-lu', { method: 'POST' });
        liste.forEach(n => { n.lu = true; });
        dessiner();
      } catch (e) { toast(e.message, 'error'); }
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
      demarrer() { charger(); connecterTempsReel(); },
      arreter() { if (client) client.deactivate(); },
    };
  })();

  return { api, ApiError, token, setToken, el, $, svgIcon, etat, toast, dialogue, verifierNouveau, init, pill, date, heure, jour, creneau, isoJour, isoLocal, STATUTS, TYPES_SALLE, CATEGORIES_EQUIPEMENT, TYPES_RESA, ROLES, MOIS_COURT };
})();
