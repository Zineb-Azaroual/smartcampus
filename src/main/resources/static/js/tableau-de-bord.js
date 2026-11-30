'use strict';

(async () => {
  const { el, $, api } = SC;
  const user = await SC.init('tableau-de-bord.html', ['ADMIN']);
  if (!user) return;

  const form = $('#filtres');
  const contenu = $('#contenu');
  const tooltip = $('#tooltip');
  const pct = v => (Math.round(v * 1000) / 10).toLocaleString('fr-FR') + ' %';
  const nb = v => v.toLocaleString('fr-FR');

  const fin = new Date();
  form.au.value = SC.isoJour(fin);
  form.du.value = SC.isoJour(new Date(fin.getTime() - 27 * 86400000));

  try {
    const deps = await api('/api/departements');
    form.departement.append(...deps.map(d => el('option', { value: d.id }, d.nom)));
  } catch (e) { SC.toast('Départements indisponibles : ' + e.message, 'error'); }

  function params() {
    const p = new URLSearchParams({ du: form.du.value, au: form.au.value });
    if (form.departement.value) p.set('departementId', form.departement.value);
    if (form.type.value) p.set('type', form.type.value);
    return p;
  }

  // ---------------------------------------------------------------- infobulle partagée
  function survol(node, texte) {
    const montrer = e => {
      tooltip.textContent = texte;
      tooltip.classList.remove('hidden');
      const r = node.getBoundingClientRect();
      const x = e && e.clientX ? e.clientX : r.left + r.width / 2;
      tooltip.style.left = Math.min(x + 12, window.innerWidth - 250) + 'px';
      tooltip.style.top = (r.top - 8 - tooltip.offsetHeight < 0 ? r.bottom + 8 : r.top - 8 - tooltip.offsetHeight) + 'px';
    };
    const cacher = () => tooltip.classList.add('hidden');
    node.addEventListener('mousemove', montrer);
    node.addEventListener('focus', () => montrer(null));
    node.addEventListener('mouseleave', cacher);
    node.addEventListener('blur', cacher);
    node.setAttribute('aria-label', texte);
  }

  // ---------------------------------------------------------------- rendu
  function tuile(label, valeur, sous) {
    return el('div', { class: 'card kpi' }, el('div', { class: 'label' }, label), el('div', { class: 'value' }, valeur), sous ? el('div', { class: 'sub' }, sous) : null);
  }

  function topSalles(d) {
    const carte = el('div', { class: 'card chart-card' }, el('h2', {}, 'Salles les plus utilisées'),
      el('p', { class: 'desc' }, 'Heures confirmées et taux d’occupation, 10 premières salles.'));
    if (!d.topSalles.length) { carte.append(el('div', { class: 'state' }, 'Aucune heure confirmée sur la période.')); return carte; }
    const max = Math.max(...d.topSalles.map(s => s.taux), 0.01);
    carte.append(el('div', { class: 'hbars' }, d.topSalles.map(s => {
      const fill = el('div', { class: 'fill' });
      fill.style.width = (s.taux / max * 100) + '%';
      const ligne = el('div', { class: 'hbar', tabindex: 0 },
        el('span', { class: 'code' }, s.code), el('div', { class: 'track' }, fill),
        el('span', { class: 'val' }, nb(s.heures) + ' h · ' + pct(s.taux)));
      survol(ligne, s.code + ' (' + (s.departement || 'espace commun') + ') : ' + nb(s.heures) + ' h confirmées, ' + pct(s.taux) + ' d’occupation');
      return ligne;
    })));
    return carte;
  }

  // Rampe séquentielle bleue (clair → foncé) pour la carte de chaleur
  const RAMPE = ['#f3f6fb', '#cce3fd', '#9dc8f7', '#6aabf1', '#338ced', '#2370cd', '#1757ac', '#0e3d7e'];
  function couleur(v) { return RAMPE[Math.min(RAMPE.length - 1, Math.round(v * (RAMPE.length - 1)))]; }

  function carteChaleur(d) {
    const h = d.heatmap;
    const carte = el('div', { class: 'card chart-card' }, el('h2', {}, 'Périodes de forte occupation'),
      el('p', { class: 'desc' }, 'Part des salles occupées, par jour de semaine et par heure.'));
    const table = el('table', { class: 'heat' },
      el('thead', {}, el('tr', {}, el('th'), h.heures.map(x => el('th', { scope: 'col' }, x.replace(':00', 'h'))))),
      el('tbody', {}, h.jours.map((jour, i) => el('tr', {}, el('th', { class: 'rowh', scope: 'row' }, jour),
        h.taux[i].map((v, j) => {
          const td = el('td', { tabindex: 0 }, v >= 0.005 ? Math.round(v * 100) : '');
          td.style.background = couleur(v);
          td.style.color = v > 0.55 ? '#fff' : 'var(--text)';
          survol(td, jour + ' ' + h.heures[j] + ' : ' + pct(v) + ' des salles occupées');
          return td;
        })))));
    carte.append(el('div', { class: 'table-wrap' }, table),
      el('div', { class: 'legend' }, el('span', {}, '0 %'), el('span', { class: 'ramp' }, RAMPE.map(c => { const i = el('i'); i.style.background = c; return i; })), el('span', {}, '100 %'),
        el('span', {}, 'Valeurs en %.')));
    return carte;
  }

  const SERIES = [
    { cle: 'confirmees', label: 'Confirmées', couleur: 'var(--series-1)' },
    { cle: 'enAttente', label: 'En attente', couleur: 'var(--series-2)' },
    { cle: 'refuseesAnnulees', label: 'Refusées ou annulées', couleur: 'var(--series-3)' },
  ];

  function parJour(d) {
    const jours = d.parJour.map(j => ({ ...j, refuseesAnnulees: j.refusees + j.annulees }));
    const max = Math.max(1, ...jours.map(j => j.confirmees + j.enAttente + j.refuseesAnnulees));
    const vue = el('div');
    const tableau = el('div', { class: 'table-wrap hidden' }, el('table', {},
      el('thead', {}, el('tr', {}, el('th', {}, 'Date'), SERIES.map(s => el('th', { class: 'num' }, s.label)))),
      el('tbody', {}, jours.map(j => el('tr', {}, el('td', {}, SC.jour(SC.date(j.date))), SERIES.map(s => el('td', { class: 'num' }, j[s.cle])))))));
    const barres = el('div', { class: 'vbars', role: 'img', 'aria-label': 'Réservations par jour, détail dans le tableau' }, jours.map(j => {
      const total = j.confirmees + j.enAttente + j.refuseesAnnulees;
      const jd = SC.date(j.date);
      const barre = el('div', { class: 'vbar' + (jd.getDay() === 0 || jd.getDay() === 6 ? ' weekend' : ''), tabindex: 0 },
        SERIES.filter(s => j[s.cle] > 0).map(s => {
          const seg = el('span');
          seg.style.height = (j[s.cle] / max * 100) + '%';
          seg.style.background = s.couleur;
          return seg;
        }));
      survol(barre, SC.jour(jd) + ' : ' + total + ' réservation(s) — ' + SERIES.map(s => s.label.toLowerCase() + ' ' + j[s.cle]).join(', '));
      return barre;
    }));
    const premier = jours[0], dernier = jours[jours.length - 1];
    vue.append(barres, el('div', { class: 'axis-x' },
      el('span', {}, premier ? SC.jour(SC.date(premier.date)) : ''), el('span', {}, 'max ' + max + ' / jour'), el('span', {}, dernier ? SC.jour(SC.date(dernier.date)) : '')));
    const bascule = el('button', { class: 'btn btn-ghost btn-sm', type: 'button', 'aria-expanded': 'false' }, 'Voir en tableau');
    bascule.addEventListener('click', () => {
      const ouvert = tableau.classList.toggle('hidden') === false;
      vue.classList.toggle('hidden', ouvert);
      bascule.textContent = ouvert ? 'Voir le graphique' : 'Voir en tableau';
      bascule.setAttribute('aria-expanded', String(ouvert));
    });
    return el('div', { class: 'card chart-card' },
      el('div', { class: 'row' }, el('h2', {}, 'Réservations par jour'), el('span', { class: 'spacer' }), bascule),
      el('p', { class: 'desc' }, 'Par jour de début et par statut.'),
      vue, tableau,
      el('div', { class: 'legend' }, SERIES.map(s => { const i = el('i'); i.style.background = s.couleur; return el('span', {}, i, s.label); })));
  }

  function sousUtilisees(d) {
    const carte = el('div', { class: 'card chart-card' }, el('h2', {}, 'Salles rarement utilisées'),
      el('p', { class: 'desc' }, 'Taux d’occupation inférieur à ' + pct(d.seuilSousUtilisation) + '.'));
    if (!d.sousUtilisees.length) { carte.append(el('div', { class: 'state' }, 'Aucune salle sous le seuil.')); return carte; }
    carte.append(el('ul', { class: 'simple-list' }, d.sousUtilisees.map(s => el('li', {},
      el('span', {}, el('strong', {}, s.code), ' ', el('span', { class: 'muted small' }, SC.TYPES_SALLE[s.type] + (s.departement ? ' · ' + s.departement : ''))),
      el('span', { class: 'muted' }, nb(s.heures) + ' h · ' + pct(s.taux))))));
    return carte;
  }

  async function charger() {
    if (!form.du.value || !form.au.value) { SC.etat(contenu, 'error', 'Indiquez la période.'); return; }
    if (form.au.value < form.du.value) { SC.etat(contenu, 'error', 'La date de fin doit être après la date de début.'); return; }
    SC.etat(contenu, 'loading', 'Calcul des indicateurs…');
    try {
      const d = await api('/api/dashboard?' + params());
      $('#definition').textContent = 'Taux d’occupation = heures réservées (confirmées) ÷ heures d’ouverture ('
        + d.ouverture + '–' + d.fermeture + '), sur ' + d.nombreSalles + ' salle(s).';
      const c = d.chiffres;
      if (!c.total && !c.heuresConfirmees) {
        SC.etat(contenu, 'empty', 'Aucune réservation sur cette période.', 'Élargissez la période ou retirez un filtre.');
        return;
      }
      contenu.replaceChildren(
        el('div', { class: 'kpis' },
          tuile('Réservations', nb(c.total), 'commençant sur la période'),
          tuile('Confirmées', nb(c.confirmees), c.enAttente ? nb(c.enAttente) + ' en attente' : null),
          tuile('Refusées ou annulées', nb(c.refusees + c.annulees), nb(c.refusees) + ' refusées · ' + nb(c.annulees) + ' annulées'),
          tuile('Occupation moyenne', pct(c.tauxMoyen), nb(c.heuresConfirmees) + ' h confirmées')),
        el('div', { class: 'grid-2 section' }, topSalles(d), sousUtilisees(d)),
        el('div', { class: 'section' }, carteChaleur(d)),
        el('div', { class: 'section' }, parJour(d)));
    } catch (e) {
      SC.etat(contenu, 'error', 'Impossible de calculer les indicateurs.', e.message);
    }
  }

  $('#export').addEventListener('click', async () => {
    try {
      const res = await api('/api/dashboard/export.csv?' + params(), { raw: true });
      const blob = await res.blob();
      const lien = el('a', { href: URL.createObjectURL(blob), download: 'smartcampus-occupation-' + form.du.value + '-' + form.au.value + '.csv' });
      document.body.append(lien);
      lien.click();
      setTimeout(() => { URL.revokeObjectURL(lien.href); lien.remove(); }, 1000);
    } catch (e) { SC.toast('Export impossible : ' + e.message, 'error'); }
  });
  form.addEventListener('submit', e => { e.preventDefault(); charger(); });
  charger();
})();
