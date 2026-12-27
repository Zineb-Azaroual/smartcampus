'use strict';

(async () => {
  const { el, $, api } = SC;
  const user = await SC.init('emploi-du-temps.html');
  if (!user) return;

  const { debut: HEURE_DEBUT, fin: HEURE_FIN } = SC.PLAGE;
  const JOURS = ['Lun', 'Mar', 'Mer', 'Jeu', 'Ven', 'Sam'];
  const grille = $('#grille');
  let reference = new Date();

  $('#perimetre').textContent = user.role === 'STUDENT'
    ? (user.groupe ? 'Cours du groupe ' + user.groupe + ' et vos demandes.' : 'Vos demandes. Aucun groupe ne vous est attribué : contactez l’administration.')
    : user.role === 'PROFESSOR' ? 'Vos cours et vos réservations.' : 'Toutes les réservations confirmées du campus.';

  function lundiDe(d) {
    const x = new Date(d.getFullYear(), d.getMonth(), d.getDate());
    const decalage = (x.getDay() + 6) % 7;
    x.setDate(x.getDate() - decalage);
    return x;
  }

  async function prochainCours() {
    if (user.role === 'ADMIN') return;
    try {
      const { cours } = await api('/api/emploi-du-temps/prochain-cours');
      const zone = $('#prochain');
      if (!cours) { zone.replaceChildren(); return; }
      const enCours = SC.date(cours.debut).getTime() <= Date.now();
      zone.replaceChildren(el('div', { class: 'next-class' },
        el('div', { class: 'salle' }, cours.salleCode),
        el('div', {},
          el('div', { class: 'title' }, cours.motif.replace(/^Cours : /, '')),
          el('div', { class: 'quand' }, (enCours ? 'En ce moment, ' : 'Prochain cours : ') + SC.creneau(cours.debut, cours.fin)))));
    } catch { /* encart facultatif : la grille reste affichée */ }
  }

  let tour = 0;
  /** sens : 1 semaine suivante, -1 précédente ; la grille glisse dans cette direction. */
  async function charger(sens = 0) {
    const moi = ++tour;
    const lundi = lundiDe(reference);
    const samedi = new Date(lundi); samedi.setDate(lundi.getDate() + 5);
    const titreSemaine = 'Semaine du ' + lundi.getDate() + ' ' + (lundi.getMonth() !== samedi.getMonth() ? SC.MOIS_COURT[lundi.getMonth()] + ' ' : '')
      + 'au ' + samedi.getDate() + ' ' + SC.MOIS_COURT[samedi.getMonth()] + ' ' + samedi.getFullYear();
    SC.etat(grille, 'loading', 'Chargement de la semaine…');
    try {
      const data = await api('/api/emploi-du-temps?semaine=' + SC.isoJour(lundi));
      if (moi !== tour) return; // une autre semaine a été demandée entre-temps
      $('#semaine-titre').textContent = titreSemaine;
      dessiner(lundi, data.creneaux, sens);
    } catch (e) {
      if (moi !== tour) return;
      $('#semaine-titre').textContent = titreSemaine;
      SC.etat(grille, 'error', "Impossible de charger l'emploi du temps.", e.message);
    }
  }

  const titre = c => c.salleCode + (c.groupe && user.role !== 'STUDENT' ? ' · ' + c.groupe : '');
  const motif = c => c.motif.replace(/^Cours : /, '');

  /** Créneaux simultanés côte à côte : pour chacun, sa voie et le nombre de voies de son paquet. */
  function repartir(liste) {
    const places = new Map();
    let paquet = [], fins = [], finPaquet = '';
    const clore = () => { paquet.forEach(([c, voie]) => places.set(c, { voie, total: fins.length })); paquet = []; fins = []; };
    [...liste].sort((a, b) => a.debut.localeCompare(b.debut) || b.fin.localeCompare(a.fin)).forEach(c => {
      if (c.debut >= finPaquet) { clore(); finPaquet = ''; }
      let voie = fins.findIndex(f => f <= c.debut);
      if (voie < 0) voie = fins.length;
      fins[voie] = c.fin;
      paquet.push([c, voie]);
      if (c.fin > finPaquet) finPaquet = c.fin;
    });
    clore();
    return places;
  }

  /** Version téléphone : la semaine en liste, jour par jour (affichée par la feuille de style). */
  function agenda(jours, creneaux) {
    return el('div', { class: 'agenda' }, jours.map(j => {
      const duJour = creneaux.filter(c => c.debut.slice(0, 10) === j.iso).sort((a, b) => a.debut.localeCompare(b.debut));
      if (!duJour.length) return null;
      return [el('h3', {}, SC.jour(j.d)), el('ul', {}, duJour.map(c => el('li', {},
        el('time', {}, SC.heure(SC.date(c.debut)) + '–' + SC.heure(SC.date(c.fin))),
        el('div', {}, el('strong', {}, titre(c)), ' ', c.statut === 'EN_ATTENTE' ? SC.pill('EN_ATTENTE') : null, el('div', { class: 'muted' }, motif(c))))))];
    }));
  }

  function dessiner(lundi, creneaux, sens) {
    const aujourdhui = SC.isoJour(new Date());
    const semaine = el('div', { class: 'week', role: 'region', 'aria-label': 'Emploi du temps de la semaine' });
    const hauteur = (HEURE_FIN - HEURE_DEBUT);

    semaine.append(el('div', { class: 'day-head' }));
    const jours = JOURS.map((nom, i) => {
      const d = new Date(lundi); d.setDate(lundi.getDate() + i);
      return { nom, d, iso: SC.isoJour(d) };
    });
    jours.forEach(j => semaine.append(el('div', { class: 'day-head' + (j.iso === aujourdhui ? ' today' : '') },
      j.nom, el('span', { class: 'num' }, j.d.getDate()))));

    const heures = el('div', { class: 'hours' });
    heures.style.height = 'calc(var(--hour) * ' + hauteur + ')';
    for (let h = HEURE_DEBUT; h < HEURE_FIN; h++) {
      const s = el('span', {}, String(h).padStart(2, '0') + ':00');
      s.style.top = 'calc(var(--hour) * ' + (h - HEURE_DEBUT) + ')';
      if (h > HEURE_DEBUT) heures.append(s);
    }
    semaine.append(heures);

    let horsGrille = 0;
    jours.forEach(j => {
      const col = el('div', { class: 'col' + (j.iso === aujourdhui ? ' today' : '') });
      col.style.height = 'calc(var(--hour) * ' + hauteur + ')';
      const duJour = creneaux.filter(c => c.debut.slice(0, 10) === j.iso);
      const voies = repartir(duJour);
      duJour.forEach(c => {
        const a = SC.date(c.debut), b = SC.date(c.fin);
        const debutH = Math.max(a.getHours() + a.getMinutes() / 60, HEURE_DEBUT);
        const finH = Math.min(b.getHours() + b.getMinutes() / 60 + (b.getDate() !== a.getDate() ? 24 : 0), HEURE_FIN);
        if (finH <= debutH) { horsGrille++; return; }
        const cls = 'slot' + (c.statut === 'EN_ATTENTE' ? ' attente' : c.type === 'EVENEMENT' ? ' evenement' : '');
        const bloc = el('div', { class: cls, tabindex: 0, dataset: { cle: [c.salleCode, c.statut, c.debut, c.fin, c.motif].join('|') },
          title: c.salleCode + ' · ' + c.motif + ' · ' + SC.heure(a) + '–' + SC.heure(b) },
          el('strong', {}, titre(c)), SC.heure(a) + '–' + SC.heure(b), el('br'), motif(c),
          c.statut === 'EN_ATTENTE' ? el('span', { class: 'sr-only' }, ' (demande en attente)') : null);
        const { voie, total } = voies.get(c);
        if (total > 2) bloc.classList.add('serre'); // trop étroit : seul le code de la salle reste, le survol déplie
        bloc.style.top = 'calc(var(--hour) * ' + (debutH - HEURE_DEBUT) + ' + 1px)';
        bloc.style.height = 'calc(var(--hour) * ' + (finH - debutH) + ' - 2px)';
        bloc.style.left = 'calc(' + (voie / total * 100) + '% + 2px)';
        bloc.style.width = 'calc(' + (100 / total) + '% - 4px)';
        col.append(bloc);
      });
      const now = new Date();
      const hNow = now.getHours() + now.getMinutes() / 60;
      if (j.iso === aujourdhui && hNow > HEURE_DEBUT && hNow < HEURE_FIN) {
        const trait = el('div', { class: 'now', title: 'Maintenant' });
        trait.style.top = 'calc(var(--hour) * ' + (hNow - HEURE_DEBUT) + ')';
        col.append(trait);
      }
      semaine.append(col);
    });
    const contenu = [semaine, agenda(jours, creneaux)];
    if (!creneaux.length) {
      contenu.unshift(el('div', { class: 'alert alert-info' }, 'Aucun créneau cette semaine.'));
    }
    if (horsGrille) {
      contenu.push(el('p', { class: 'small muted' }, horsGrille + ' créneau(x) en dehors de 08:00–20:00 ne sont pas affichés.'));
    }
    SC.remplir(grille, contenu, sens);
  }

  $('#prec').addEventListener('click', () => { reference.setDate(reference.getDate() - 7); charger(-1); });
  $('#suiv').addEventListener('click', () => { reference.setDate(reference.getDate() + 7); charger(1); });
  $('#auj').addEventListener('click', () => { const avant = lundiDe(reference); reference = new Date(); charger(Math.sign(lundiDe(reference) - avant)); });
  document.addEventListener('sc:notification', () => { charger(); prochainCours(); });
  prochainCours();
  charger();
})();
