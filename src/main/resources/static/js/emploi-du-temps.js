'use strict';

(async () => {
  const { el, $, api } = SC;
  const user = await SC.init('emploi-du-temps.html');
  if (!user) return;

  const HEURE_DEBUT = 8;
  const HEURE_FIN = 20;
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
      zone.replaceChildren(el('div', { class: 'card next-class' },
        el('div', {}, el('div', { class: 'label' }, enCours ? 'Cours en ce moment' : 'Prochain cours'),
          el('div', { class: 'title' }, el('strong', {}, cours.salleCode), ' · ', cours.motif),
          el('div', { class: 'muted small' }, SC.creneau(cours.debut, cours.fin)))));
    } catch { /* encart facultatif : la grille reste affichée */ }
  }

  async function charger() {
    const lundi = lundiDe(reference);
    const samedi = new Date(lundi); samedi.setDate(lundi.getDate() + 5);
    $('#semaine-titre').textContent = 'Semaine du ' + lundi.getDate() + ' ' + (lundi.getMonth() !== samedi.getMonth() ? SC.MOIS_COURT[lundi.getMonth()] + ' ' : '')
      + 'au ' + samedi.getDate() + ' ' + SC.MOIS_COURT[samedi.getMonth()] + ' ' + samedi.getFullYear();
    SC.etat(grille, 'loading', 'Chargement de la semaine…');
    try {
      const data = await api('/api/emploi-du-temps?semaine=' + SC.isoJour(lundi));
      dessiner(lundi, data.creneaux);
    } catch (e) {
      SC.etat(grille, 'error', "Impossible de charger l'emploi du temps.", e.message);
    }
  }

  function dessiner(lundi, creneaux) {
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
      creneaux.filter(c => c.debut.slice(0, 10) === j.iso).forEach(c => {
        const a = SC.date(c.debut), b = SC.date(c.fin);
        const debutH = Math.max(a.getHours() + a.getMinutes() / 60, HEURE_DEBUT);
        const finH = Math.min(b.getHours() + b.getMinutes() / 60 + (b.getDate() !== a.getDate() ? 24 : 0), HEURE_FIN);
        if (finH <= debutH) { horsGrille++; return; }
        const cls = 'slot' + (c.statut === 'EN_ATTENTE' ? ' attente' : c.type === 'EVENEMENT' ? ' evenement' : '');
        const bloc = el('div', { class: cls, tabindex: 0,
          title: c.salleCode + ' · ' + c.motif + ' · ' + SC.heure(a) + '–' + SC.heure(b) },
          el('strong', {}, c.salleCode + (c.groupe && user.role !== 'STUDENT' ? ' · ' + c.groupe : '')),
          el('span', { class: 't' }, SC.heure(a) + '–' + SC.heure(b)), el('br'),
          c.motif.replace(/^Cours : /, ''),
          c.statut === 'EN_ATTENTE' ? el('span', { class: 'sr-only' }, ' (demande en attente)') : null);
        bloc.style.top = 'calc(var(--hour) * ' + (debutH - HEURE_DEBUT) + ')';
        bloc.style.height = 'calc(var(--hour) * ' + (finH - debutH) + ' - 2px)';
        col.append(bloc);
      });
      semaine.append(col);
    });
    const contenu = [semaine];
    if (!creneaux.length) {
      contenu.unshift(el('div', { class: 'alert alert-info' }, 'Aucun créneau cette semaine.'));
    }
    if (horsGrille) {
      contenu.push(el('p', { class: 'small muted card-pad' }, horsGrille + ' créneau(x) en dehors de 08:00–20:00 ne sont pas affichés.'));
    }
    grille.replaceChildren(...contenu);
  }

  $('#prec').addEventListener('click', () => { reference.setDate(reference.getDate() - 7); charger(); });
  $('#suiv').addEventListener('click', () => { reference.setDate(reference.getDate() + 7); charger(); });
  $('#auj').addEventListener('click', () => { reference = new Date(); charger(); });
  document.addEventListener('sc:notification', () => { charger(); prochainCours(); });
  prochainCours();
  charger();
})();
