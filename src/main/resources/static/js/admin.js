'use strict';

(async () => {
  const { el, $, api } = SC;
  const user = await SC.init('admin.html', ['ADMIN']);
  if (!user) return;

  // ---------------------------------------------------------------- onglets
  const onglets = [...document.querySelectorAll('.tab')];
  const charges = new Set();
  function ouvrir(nom) {
    onglets.forEach(t => {
      const actif = t.dataset.tab === nom;
      t.setAttribute('aria-selected', String(actif));
      t.tabIndex = actif ? 0 : -1;
      $('#panel-' + t.dataset.tab).classList.toggle('hidden', !actif);
    });
    try { history.replaceState(null, '', '#' + nom); } catch { /* sans importance */ }
    if (!charges.has(nom)) { charges.add(nom); CHARGEURS[nom](); }
  }
  onglets.forEach((t, i) => {
    t.addEventListener('click', () => ouvrir(t.dataset.tab));
    t.addEventListener('keydown', e => {
      const delta = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0;
      if (!delta) return;
      const suivant = onglets[(i + delta + onglets.length) % onglets.length];
      suivant.focus();
      ouvrir(suivant.dataset.tab);
    });
  });

  // ---------------------------------------------------------------- demandes (RG5)
  const zoneDemandes = $('#demandes');
  const statsAdmin = $('#stats-admin');
  const adminStats = { demandesSalles: '…', demandesEquip: '…' };

  function majStatsAdmin() {
    if (!statsAdmin) return;
    const I_WAIT = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="10"/><polyline points="12 6 12 12 16 14"/></svg>';
    const I_EQ = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="2" y="4" width="20" height="12" rx="2"/><path d="M12 16v4"/><path d="M8 20h8"/></svg>';
    const I_ROOM = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 21h18"/><path d="M5 21V7l7-4 7 4v14"/></svg>';
    const I_CHART = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M3 3v18h18"/><path d="m19 9-5 5-4-4-3 3"/></svg>';
    const card = (icon, cls, val, label, onClick) => el('button', {
      type: 'button', class: 'stat-card',
      style: 'text-align:left;cursor:pointer;font:inherit;width:100%',
      onclick: onClick,
    },
      el('div', { class: 'stat-icon ' + cls }, SC.svgIcon(icon)),
      el('div', { class: 'stat-meta' }, el('div', { class: 'stat-value' }, val), el('div', { class: 'stat-label' }, label)));
    statsAdmin.replaceChildren(
      card(I_WAIT, 'warn', adminStats.demandesSalles, 'Demandes salles en attente', () => ouvrir('demandes')),
      card(I_EQ, 'purple', adminStats.demandesEquip, 'Demandes équipements en attente', () => ouvrir('equipements')),
      card(I_ROOM, 'ok', 'Catalogue', 'Gérer salles & départements', () => ouvrir('salles')),
      card(I_CHART, '', 'Stats', 'Ouvrir le tableau de bord', () => { location.href = 'tableau-de-bord.html'; }));
  }

  async function chargerDemandes() {
    SC.etat(zoneDemandes, 'loading', 'Chargement des demandes…');
    try {
      const liste = await api('/api/reservations/en-attente');
      $('#nb-demandes').textContent = liste.length;
      adminStats.demandesSalles = liste.length;
      majStatsAdmin();
      if (!liste.length) {
        SC.etat(zoneDemandes, 'empty', 'Aucune demande en attente.', 'Les nouvelles demandes des étudiants apparaissent ici et dans vos notifications.');
        return;
      }
      const concurrentes = r => liste.filter(o => o.id !== r.id && o.salleId === r.salleId && o.debut < r.fin && o.fin > r.debut);
      zoneDemandes.replaceChildren(el('ul', { class: 'resa-list' }, liste.map(r => {
        const d = SC.date(r.debut);
        const passee = d.getTime() <= Date.now();
        const autres = concurrentes(r);
        return el('li', { class: 'resa' },
          el('div', { class: 'date-block', 'aria-hidden': 'true' }, el('span', { class: 'd' }, d.getDate()), el('span', { class: 'm' }, SC.MOIS_COURT[d.getMonth()])),
          el('div', {},
            el('div', { class: 'title' }, r.salleCode + ' · ' + r.motif),
            el('div', { class: 'meta' }, SC.creneau(r.debut, r.fin)),
            el('div', { class: 'meta' }, 'Demandé par ' + r.demandeurNom + ' · ' + SC.jour(SC.date(r.creeLe))),
            passee ? el('div', { class: 'reason' }, 'Créneau passé : à refuser.') : null,
            autres.length ? el('span', { class: 'note' }, 'Même salle, même créneau que ' + autres.map(o => o.demandeurNom).join(', ')
              + '. Valider cette demande refusera ' + (autres.length > 1 ? 'les autres' : "l'autre") + '.') : null),
          el('div', { class: 'resa-actions' },
            el('button', { class: 'btn btn-danger btn-sm', type: 'button', onclick: () => refuser(r) }, 'Refuser'),
            passee ? null : el('button', { class: 'btn btn-primary btn-sm', type: 'button', onclick: () => valider(r) }, 'Valider')));
      })));
    } catch (e) {
      $('#nb-demandes').textContent = '!';
      SC.etat(zoneDemandes, 'error', 'Impossible de charger les demandes.', e.message);
    }
  }

  async function valider(r) {
    try {
      await api('/api/reservations/' + r.id + '/validation', { method: 'POST' });
      SC.toast('Demande validée. ' + r.demandeurNom + ' est prévenu(e).');
      charges.delete('reservations');
    } catch (e) {
      SC.toast(e.message, 'error');
    }
    chargerDemandes();
  }

  async function refuser(r) {
    const ok = await SC.dialogue({
      titre: 'Refuser la demande',
      texte: r.demandeurNom + ' · ' + r.salleCode + ' · ' + SC.creneau(r.debut, r.fin),
      contenu: el('div', { class: 'field' }, el('label', { for: 'raison-refus' }, 'Raison (envoyée à l’étudiant)'),
        el('textarea', { id: 'raison-refus', name: 'raison', maxlength: 500, required: true })),
      bouton: 'Refuser la demande',
      danger: true,
      onConfirm: f => {
        const raison = f.raison.value.trim();
        if (!raison) { f.raison.focus(); throw new Error('Indiquez la raison du refus.'); }
        return api('/api/reservations/' + r.id + '/refus', { method: 'POST', body: { raison } });
      },
    });
    if (ok) { SC.toast('Demande refusée.'); chargerDemandes(); }
  }

  // ---------------------------------------------------------------- toutes les réservations (UC8)
  const formResa = $('#filtre-resa');
  const zoneResa = $('#reservations');
  const aujourdhui = new Date();
  formResa.du.value = SC.isoJour(aujourdhui);
  formResa.au.value = SC.isoJour(new Date(aujourdhui.getTime() + 13 * 86400000));

  async function chargerReservations() {
    const params = new URLSearchParams({ du: formResa.du.value, au: formResa.au.value });
    if (formResa.statut.value) params.set('statut', formResa.statut.value);
    SC.etat(zoneResa, 'loading', 'Chargement…');
    try {
      const liste = await api('/api/reservations?' + params);
      if (!liste.length) { SC.etat(zoneResa, 'empty', 'Aucune réservation sur cette période.'); return; }
      const now = Date.now();
      zoneResa.replaceChildren(el('div', { class: 'table-wrap' }, el('table', {},
        el('thead', {}, el('tr', {}, ['Créneau', 'Salle', 'Type', 'Demandeur', 'Motif', 'Statut', ''].map(h => el('th', {}, h)))),
        el('tbody', {}, liste.map(r => {
          const modifiable = (r.statut === 'CONFIRMEE' || r.statut === 'EN_ATTENTE') && SC.date(r.fin).getTime() > now;
          return el('tr', {},
            el('td', {}, SC.creneau(r.debut, r.fin)),
            el('td', { class: 'code' }, r.salleCode),
            el('td', {}, SC.TYPES_RESA[r.type] + (r.groupe ? ' · ' + r.groupe : '')),
            el('td', {}, r.demandeurNom),
            el('td', {}, r.motif),
            el('td', {}, SC.pill(r.statut)),
            el('td', { class: 'num' }, modifiable ? el('div', { class: 'row end' },
              el('button', { class: 'btn btn-sm', type: 'button', onclick: async () => { if (await ActionsReservation.changerSalle(r)) { SC.toast('Salle modifiée.'); chargerReservations(); } } }, 'Changer de salle'),
              el('button', { class: 'btn btn-danger btn-sm', type: 'button', onclick: async () => { if (await ActionsReservation.annuler(r, { parAdmin: true })) { SC.toast('Réservation annulée.'); chargerReservations(); } } }, 'Annuler'))
              : null));
        })))));
    } catch (e) {
      SC.etat(zoneResa, 'error', 'Impossible de charger les réservations.', e.message);
    }
  }
  formResa.addEventListener('submit', e => { e.preventDefault(); chargerReservations(); });

  // ---------------------------------------------------------------- salles et départements (UC9, RG10)
  let departements = [];
  const zoneSalles = $('#salles');
  const zoneDeps = $('#departements');

  async function chargerSalles() {
    SC.etat(zoneSalles, 'loading', 'Chargement…');
    try {
      const [deps, salles] = await Promise.all([api('/api/departements'), api('/api/salles')]);
      departements = deps;
      dessinerDepartements();
      zoneSalles.replaceChildren(el('div', { class: 'table-wrap' }, el('table', {},
        el('thead', {}, el('tr', {}, el('th', {}, 'Salle'), el('th', {}, 'Type'), el('th', {}, 'Département'), el('th', { class: 'num' }, 'Places'), el('th', {}))),
        el('tbody', {}, salles.map(s => el('tr', {},
          el('td', { class: 'code' }, s.code), el('td', {}, SC.TYPES_SALLE[s.type]), el('td', {}, s.departementNom || '—'),
          el('td', { class: 'num' }, s.capacite),
          el('td', { class: 'num' }, el('button', { class: 'btn btn-ghost btn-sm', type: 'button', onclick: () => editerSalle(s) }, 'Modifier'))))))));
    } catch (e) {
      SC.etat(zoneSalles, 'error', 'Impossible de charger les salles.', e.message);
    }
  }

  function dessinerDepartements() {
    if (!departements.length) { SC.etat(zoneDeps, 'empty', 'Aucun département.'); return; }
    zoneDeps.replaceChildren(el('ul', { class: 'simple-list' }, departements.map(d => el('li', {},
      el('span', {}, d.nom),
      el('button', { class: 'btn btn-ghost btn-sm', type: 'button', onclick: () => renommer(d) }, 'Renommer')))));
  }

  async function renommer(d) {
    const ok = await SC.dialogue({
      titre: 'Renommer le département',
      contenu: el('div', { class: 'field' }, el('label', { for: 'dep-nom' }, 'Nom'), el('input', { id: 'dep-nom', name: 'nom', value: d.nom, maxlength: 100, required: true })),
      bouton: 'Enregistrer',
      onConfirm: f => api('/api/departements/' + d.id, { method: 'PUT', body: { nom: f.nom.value } }),
    });
    if (ok) { SC.toast('Département renommé.'); chargerSalles(); }
  }

  $('#form-dep').addEventListener('submit', async e => {
    e.preventDefault();
    const input = $('#nom-dep');
    if (!input.value.trim()) { input.focus(); return; }
    try {
      await api('/api/departements', { method: 'POST', body: { nom: input.value } });
      input.value = '';
      SC.toast('Département ajouté.');
      chargerSalles();
    } catch (err) { SC.toast(err.message, 'error'); }
  });

  async function editerSalle(s) {
    const type = el('select', { name: 'type', id: 's-type' }, Object.entries(SC.TYPES_SALLE).map(([v, l]) => el('option', { value: v, selected: s && s.type === v }, l)));
    const dep = el('select', { name: 'departement', id: 's-dep' }, el('option', { value: '' }, 'Choisir…'),
      departements.map(d => el('option', { value: d.id, selected: s && s.departementId === d.id }, d.nom)));
    const zoneDep = el('div', { class: 'field' }, el('label', { for: 's-dep' }, 'Département'), dep);
    const majDep = () => zoneDep.classList.toggle('hidden', type.value === 'AMPHI');
    type.addEventListener('change', majDep);
    majDep();
    const ok = await SC.dialogue({
      titre: s ? 'Modifier ' + s.code : 'Ajouter une salle',
      texte: 'Un amphi n’appartient à aucun département.',
      contenu: el('div', { class: 'form-grid' },
        el('div', { class: 'field' }, el('label', { for: 's-code' }, 'Code'), el('input', { id: 's-code', name: 'code', value: s ? s.code : '', maxlength: 50, required: true })),
        el('div', { class: 'field' }, el('label', { for: 's-cap' }, 'Places'), el('input', { id: 's-cap', name: 'capacite', type: 'number', min: 1, max: 2000, value: s ? s.capacite : '', required: true })),
        el('div', { class: 'field' }, el('label', { for: 's-type' }, 'Type'), type),
        zoneDep),
      bouton: s ? 'Enregistrer' : 'Ajouter la salle',
      onConfirm: f => {
        const body = {
          code: f.code.value.trim(),
          type: f.type.value,
          capacite: f.capacite.value ? Number(f.capacite.value) : null,
          departementId: f.type.value === 'AMPHI' || !f.departement.value ? null : Number(f.departement.value),
        };
        if (!body.code) throw new Error('Indiquez le code de la salle.');
        return s ? api('/api/salles/' + s.id, { method: 'PUT', body }) : api('/api/salles', { method: 'POST', body });
      },
    });
    if (ok) { SC.toast(s ? 'Salle modifiée.' : 'Salle ajoutée.'); chargerSalles(); }
  }
  $('#nouvelle-salle').addEventListener('click', () => editerSalle(null));

  // ---------------------------------------------------------------- équipements (catalogue + demandes + réservations)
  const zoneDemandesEquip = $('#demandes-equip');
  const zoneCatalogueEquip = $('#catalogue-equip');
  const zoneResasEquip = $('#resas-equip-admin');
  const formResaEquip = $('#filtre-resa-equip');
  formResaEquip.eqDu = $('#eq-du');
  formResaEquip.eqAu = $('#eq-au');
  formResaEquip.eqStatut = $('#eq-statut');
  formResaEquip.eqDu.value = SC.isoJour(aujourdhui);
  formResaEquip.eqAu.value = SC.isoJour(new Date(aujourdhui.getTime() + 13 * 86400000));

  async function chargerDemandesEquipements() {
    SC.etat(zoneDemandesEquip, 'loading', 'Chargement des demandes…');
    try {
      const liste = await api('/api/reservations-equipements/en-attente');
      $('#nb-demandes-equip').textContent = liste.length;
      adminStats.demandesEquip = liste.length;
      majStatsAdmin();
      if (!liste.length) {
        SC.etat(zoneDemandesEquip, 'empty', 'Aucune demande d’équipement en attente.', 'Les nouvelles demandes des étudiants apparaissent ici.');
        return;
      }
      zoneDemandesEquip.replaceChildren(el('ul', { class: 'resa-list' }, liste.map(r => {
        const d = SC.date(r.debut);
        const passee = d.getTime() <= Date.now();
        return el('li', { class: 'resa' },
          el('div', { class: 'date-block', 'aria-hidden': 'true' }, el('span', { class: 'd' }, d.getDate()), el('span', { class: 'm' }, SC.MOIS_COURT[d.getMonth()])),
          el('div', {},
            el('div', { class: 'title' }, r.quantite + ' × ' + r.equipementNom + ' (' + r.equipementCode + ') · ' + r.motif),
            el('div', { class: 'meta' }, SC.creneau(r.debut, r.fin)),
            el('div', { class: 'meta' }, 'Demandé par ' + r.demandeurNom + ' · ' + SC.jour(SC.date(r.creeLe))),
            passee ? el('div', { class: 'reason' }, 'Créneau passé : à refuser.') : null),
          el('div', { class: 'resa-actions' },
            el('button', { class: 'btn btn-danger btn-sm', type: 'button', onclick: () => refuserEquipement(r) }, 'Refuser'),
            passee ? null : el('button', { class: 'btn btn-primary btn-sm', type: 'button', onclick: () => validerEquipement(r) }, 'Valider')));
      })));
    } catch (e) {
      $('#nb-demandes-equip').textContent = '!';
      SC.etat(zoneDemandesEquip, 'error', 'Impossible de charger les demandes.', e.message);
    }
  }

  async function validerEquipement(r) {
    try {
      await api('/api/reservations-equipements/' + r.id + '/validation', { method: 'POST' });
      SC.toast('Demande validée. ' + r.demandeurNom + ' est prévenu(e).');
    } catch (e) {
      SC.toast(e.message, 'error');
    }
    chargerDemandesEquipements();
    chargerResasEquipementsAdmin();
  }

  async function refuserEquipement(r) {
    const ok = await SC.dialogue({
      titre: 'Refuser la demande d’équipement',
      texte: r.demandeurNom + ' · ' + r.quantite + ' × ' + r.equipementNom + ' · ' + SC.creneau(r.debut, r.fin),
      contenu: el('div', { class: 'field' }, el('label', { for: 'raison-refus-eq' }, 'Raison (envoyée à l’étudiant)'),
        el('textarea', { id: 'raison-refus-eq', name: 'raison', maxlength: 500, required: true })),
      bouton: 'Refuser la demande',
      danger: true,
      onConfirm: f => {
        const raison = f.raison.value.trim();
        if (!raison) { f.raison.focus(); throw new Error('Indiquez la raison du refus.'); }
        return api('/api/reservations-equipements/' + r.id + '/refus', { method: 'POST', body: { raison } });
      },
    });
    if (ok) { SC.toast('Demande refusée.'); chargerDemandesEquipements(); chargerResasEquipementsAdmin(); }
  }

  async function chargerCatalogueEquipements() {
    SC.etat(zoneCatalogueEquip, 'loading', 'Chargement du catalogue…');
    try {
      const liste = await api('/api/equipements?inclureInactifs=true');
      if (!liste.length) {
        SC.etat(zoneCatalogueEquip, 'empty', 'Aucun équipement enregistré.', 'Ajoutez un Data Show, des tables ou des bureaux.');
        return;
      }
      zoneCatalogueEquip.replaceChildren(el('div', { class: 'table-wrap' }, el('table', {},
        el('thead', {}, el('tr', {},
          el('th', {}, 'Code'), el('th', {}, 'Équipement'), el('th', {}, 'Catégorie'),
          el('th', { class: 'num' }, 'Stock total'), el('th', {}, 'Statut'), el('th', {}))),
        el('tbody', {}, liste.map(eq => el('tr', { class: eq.actif ? '' : 'is-busy' },
          el('td', { class: 'code' }, eq.code),
          el('td', {}, el('div', { class: 'code' }, eq.nom), eq.description ? el('div', { class: 'small muted' }, eq.description) : null),
          el('td', {}, SC.CATEGORIES_EQUIPEMENT[eq.categorie] || eq.categorieLibelle),
          el('td', { class: 'num' }, eq.quantiteTotale),
          el('td', {}, eq.actif ? el('span', { class: 'pill ok' }, 'Actif') : el('span', { class: 'pill muted' }, 'Désactivé')),
          el('td', { class: 'num' }, el('div', { class: 'row end' },
            el('button', { class: 'btn btn-ghost btn-sm', type: 'button', onclick: () => editerEquipement(eq) }, 'Modifier'),
            el('button', { class: 'btn btn-sm' + (eq.actif ? ' btn-danger' : ''), type: 'button', onclick: () => basculerEquipementActif(eq) }, eq.actif ? 'Désactiver' : 'Réactiver')))))))));
    } catch (e) {
      SC.etat(zoneCatalogueEquip, 'error', 'Impossible de charger le catalogue.', e.message);
    }
  }

  async function editerEquipement(eq) {
    const catSelect = el('select', { name: 'categorie', id: 'eq-cat' },
      Object.entries(SC.CATEGORIES_EQUIPEMENT).map(([v, l]) => el('option', { value: v, selected: eq && eq.categorie === v }, l)));
    const ok = await SC.dialogue({
      titre: eq ? 'Modifier ' + eq.nom : 'Ajouter un équipement',
      contenu: el('div', { class: 'form-grid' },
        el('div', { class: 'field' }, el('label', { for: 'eq-code' }, 'Code'),
          el('input', { id: 'eq-code', name: 'code', value: eq ? eq.code : '', maxlength: 50, placeholder: 'ex. DS-02', required: true })),
        el('div', { class: 'field' }, el('label', { for: 'eq-qte' }, 'Stock total'),
          el('input', { id: 'eq-qte', name: 'quantiteTotale', type: 'number', min: 1, max: 5000, value: eq ? eq.quantiteTotale : 1, required: true })),
        el('div', { class: 'field full' }, el('label', { for: 'eq-nom' }, 'Nom'),
          el('input', { id: 'eq-nom', name: 'nom', value: eq ? eq.nom : '', maxlength: 120, placeholder: 'ex. Data Show Epson', required: true })),
        el('div', { class: 'field full' }, el('label', { for: 'eq-cat' }, 'Catégorie'), catSelect),
        el('div', { class: 'field full' }, el('label', { for: 'eq-desc' }, 'Description (facultatif)'),
          el('textarea', { id: 'eq-desc', name: 'description', maxlength: 500, placeholder: 'Caractéristiques, câbles inclus, etc.' }, eq && eq.description ? eq.description : ''))),
      bouton: eq ? 'Enregistrer' : 'Ajouter',
      onConfirm: f => {
        const body = {
          code: f.code.value.trim(),
          nom: f.nom.value.trim(),
          categorie: f.categorie.value,
          quantiteTotale: f.quantiteTotale.value ? Number(f.quantiteTotale.value) : null,
          description: f.description.value.trim() || null,
        };
        if (!body.code) throw new Error('Indiquez le code de l’équipement.');
        if (!body.nom) throw new Error('Indiquez le nom de l’équipement.');
        return eq ? api('/api/equipements/' + eq.id, { method: 'PUT', body }) : api('/api/equipements', { method: 'POST', body });
      },
    });
    if (ok) { SC.toast(eq ? 'Équipement modifié.' : 'Équipement ajouté.'); chargerCatalogueEquipements(); }
  }
  $('#nouvel-equipement').addEventListener('click', () => editerEquipement(null));

  async function basculerEquipementActif(eq) {
    const ok = await SC.dialogue({
      titre: (eq.actif ? 'Désactiver ' : 'Réactiver ') + eq.nom + ' ?',
      texte: eq.actif
        ? 'L’équipement ne pourra plus faire l’objet de nouvelles réservations. Son historique reste conservé.'
        : 'L’équipement redeviendra réservable.',
      bouton: eq.actif ? 'Désactiver' : 'Réactiver',
      danger: eq.actif,
      onConfirm: () => api('/api/equipements/' + eq.id + '/actif', { method: 'PATCH', body: { actif: !eq.actif } }),
    });
    if (ok) { SC.toast(eq.actif ? 'Équipement désactivé.' : 'Équipement réactivé.'); chargerCatalogueEquipements(); }
  }

  async function chargerResasEquipementsAdmin() {
    const params = new URLSearchParams({ du: formResaEquip.eqDu.value, au: formResaEquip.eqAu.value });
    if (formResaEquip.eqStatut.value) params.set('statut', formResaEquip.eqStatut.value);
    SC.etat(zoneResasEquip, 'loading', 'Chargement…');
    try {
      const liste = await api('/api/reservations-equipements?' + params);
      if (!liste.length) { SC.etat(zoneResasEquip, 'empty', 'Aucune réservation d’équipement sur cette période.'); return; }
      const now = Date.now();
      zoneResasEquip.replaceChildren(el('div', { class: 'table-wrap' }, el('table', {},
        el('thead', {}, el('tr', {}, ['Créneau', 'Équipement', 'Qté', 'Demandeur', 'Motif', 'Statut', ''].map(h => el('th', {}, h)))),
        el('tbody', {}, liste.map(r => {
          const modifiable = (r.statut === 'CONFIRMEE' || r.statut === 'EN_ATTENTE') && SC.date(r.fin).getTime() > now;
          return el('tr', {},
            el('td', {}, SC.creneau(r.debut, r.fin)),
            el('td', {}, el('span', { class: 'code' }, r.equipementNom), ' ', el('span', { class: 'small muted' }, '(' + r.equipementCode + ')')),
            el('td', { class: 'num' }, r.quantite),
            el('td', {}, r.demandeurNom),
            el('td', {}, r.motif),
            el('td', {}, SC.pill(r.statut)),
            el('td', { class: 'num' }, modifiable ? el('button', { class: 'btn btn-danger btn-sm', type: 'button', onclick: async () => { if (await ActionsEquipement.annuler(r, { parAdmin: true })) { SC.toast('Réservation annulée.'); chargerResasEquipementsAdmin(); chargerDemandesEquipements(); } } }, 'Annuler') : null));
        })))));
    } catch (e) {
      SC.etat(zoneResasEquip, 'error', 'Impossible de charger les réservations d’équipements.', e.message);
    }
  }
  formResaEquip.addEventListener('submit', e => { e.preventDefault(); chargerResasEquipementsAdmin(); });

  function chargerEquipements() {
    chargerDemandesEquipements();
    chargerCatalogueEquipements();
    chargerResasEquipementsAdmin();
  }

  // ---------------------------------------------------------------- utilisateurs (UC10)
  const zoneUsers = $('#utilisateurs');
  const formUser = $('#form-user');
  const majGroupe = () => $('#u-groupe-zone').classList.toggle('hidden', formUser.role.value !== 'STUDENT');
  formUser.role.addEventListener('change', majGroupe);
  majGroupe();

  async function chargerUtilisateurs() {
    SC.etat(zoneUsers, 'loading', 'Chargement…');
    try {
      const liste = await api('/api/utilisateurs');
      zoneUsers.replaceChildren(el('div', { class: 'table-wrap' }, el('table', {},
        el('thead', {}, el('tr', {}, ['Nom', 'Rôle', 'Statut', ''].map(h => el('th', {}, h)))),
        el('tbody', {}, liste.map(u => el('tr', {},
          el('td', {}, el('div', { class: 'code' }, [u.prenom, u.nom].filter(Boolean).join(' ') || '—'), el('div', { class: 'small muted' }, u.email)),
          el('td', {}, SC.ROLES[u.role] + (u.groupe ? ' · ' + u.groupe : '')),
          el('td', {}, u.actif ? el('span', { class: 'pill ok' }, 'Actif') : el('span', { class: 'pill muted' }, 'Désactivé')),
          el('td', { class: 'num' }, u.id === user.id ? el('span', { class: 'small muted' }, 'Vous')
            : el('button', { class: 'btn btn-sm' + (u.actif ? ' btn-danger' : ''), type: 'button', onclick: () => basculerActif(u) }, u.actif ? 'Désactiver' : 'Réactiver'))))))));
    } catch (e) {
      SC.etat(zoneUsers, 'error', 'Impossible de charger les comptes.', e.message);
    }
  }

  async function basculerActif(u) {
    const nom = [u.prenom, u.nom].filter(Boolean).join(' ') || u.email;
    const ok = await SC.dialogue({
      titre: (u.actif ? 'Désactiver ' : 'Réactiver ') + nom + ' ?',
      texte: u.actif ? 'La personne est déconnectée tout de suite et ne peut plus se connecter. Ses réservations restent en place. Vous pourrez réactiver le compte.'
        : 'La personne pourra de nouveau se connecter.',
      bouton: u.actif ? 'Désactiver le compte' : 'Réactiver le compte',
      danger: u.actif,
      onConfirm: () => api('/api/utilisateurs/' + u.id + '/actif', { method: 'PATCH', body: { actif: !u.actif } }),
    });
    if (ok) { SC.toast(u.actif ? 'Compte désactivé.' : 'Compte réactivé.'); chargerUtilisateurs(); }
  }

  formUser.addEventListener('submit', async e => {
    e.preventDefault();
    const erreur = $('#u-erreur');
    erreur.classList.add('hidden');
    const body = Object.fromEntries(new FormData(formUser).entries());
    if (body.role !== 'STUDENT') body.groupe = null;
    const manquant = ['prenom', 'nom', 'email', 'motDePasse'].find(k => !String(body[k] || '').trim());
    if (manquant) { formUser[manquant].focus(); erreur.textContent = 'Tous les champs sont obligatoires.'; erreur.classList.remove('hidden'); return; }
    try {
      await api('/api/utilisateurs', { method: 'POST', body });
      formUser.reset();
      majGroupe();
      SC.toast('Compte créé.');
      chargerUtilisateurs();
    } catch (err) {
      erreur.textContent = err.message;
      erreur.classList.remove('hidden');
    }
  });

  const CHARGEURS = { demandes: chargerDemandes, reservations: chargerReservations, salles: chargerSalles, equipements: chargerEquipements, utilisateurs: chargerUtilisateurs };
  document.addEventListener('sc:notification', e => {
    if (e.detail.type === 'NOUVELLE_DEMANDE') chargerDemandes();
    if (e.detail.type === 'NOUVELLE_DEMANDE_EQUIPEMENT') chargerDemandesEquipements();
  });
  const initial = location.hash.slice(1);
  chargerDemandes(); // toujours : le compteur de l'onglet Demandes reste à jour
  if (initial !== 'equipements') chargerDemandesEquipements(); // compteur de l'onglet Équipements
  charges.add('demandes');
  ouvrir(CHARGEURS[initial] ? initial : 'demandes');
})();
