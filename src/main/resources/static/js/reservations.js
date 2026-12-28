'use strict';

/** Actions partagées avec la page Administration : annuler et changer de salle. */
const ActionsReservation = (() => {
  const { el, api } = SC;

  async function annuler(r, { parAdmin = false } = {}) {
    const raison = el('textarea', { name: 'raison', maxlength: 500, required: parAdmin || null,
      placeholder: parAdmin ? 'ex. Salle fermée pour travaux' : 'Facultatif' });
    const consequences = [];
    if (r.statut === 'CONFIRMEE') consequences.push('Le créneau sera libéré pour les autres.');
    if (parAdmin) consequences.push(r.demandeurNom + ' sera prévenu(e) avec la raison.');
    if (r.type === 'COURS' && r.statut === 'CONFIRMEE') consequences.push('Les étudiants du groupe ' + r.groupe + ' seront prévenus.');
    consequences.push("L'annulation ne peut pas être reprise.");
    return SC.dialogue({
      titre: 'Annuler la réservation de ' + r.salleCode + ' ?',
      texte: SC.creneau(r.debut, r.fin) + ' · ' + r.motif,
      contenu: el('div', { class: 'stack' },
        el('ul', { class: 'small muted' }, consequences.map(c => el('li', {}, c))),
        el('div', { class: 'field' }, el('label', {}, parAdmin ? "Raison de l'annulation" : 'Raison', raison))),
      bouton: 'Annuler la réservation',
      danger: true,
      onConfirm: async f => {
        const texte = f.raison.value.trim();
        if (parAdmin && !texte) { f.raison.focus(); throw new Error("Indiquez la raison : elle est envoyée au demandeur."); }
        return api('/api/reservations/' + r.id + '/annulation', { method: 'POST', body: { raison: texte || null } });
      },
    });
  }

  async function changerSalle(r) {
    const select = el('select', { name: 'salle', required: true }, el('option', { value: '' }, 'Chargement…'));
    const info = el('p', { class: 'small muted' });
    const ouverture = SC.dialogue({
      titre: 'Changer de salle',
      texte: 'Actuellement ' + r.salleCode + ' · ' + SC.creneau(r.debut, r.fin),
      contenu: el('div', { class: 'stack' }, el('div', { class: 'field' }, el('label', {}, 'Nouvelle salle (libres sur ce créneau)', select)), info),
      bouton: 'Changer de salle',
      onConfirm: async f => {
        if (!f.salle.value) throw new Error('Choisissez une salle.');
        return api('/api/reservations/' + r.id + '/changement-salle', { method: 'POST', body: { salleId: Number(f.salle.value) } });
      },
    });
    try {
      const salles = await api('/api/salles?' + new URLSearchParams({ debut: r.debut.slice(0, 16), fin: r.fin.slice(0, 16) }));
      const libres = salles.filter(s => s.disponible && s.id !== r.salleId);
      select.replaceChildren(el('option', { value: '' }, libres.length ? 'Choisir…' : 'Aucune salle libre'),
        ...libres.map(s => el('option', { value: s.id }, s.code + ' · ' + SC.TYPES_SALLE[s.type] + ' · ' + s.capacite + ' places')));
      info.textContent = libres.length + ' salle(s) libre(s). La personne concernée sera prévenue du changement.';
    } catch (e) {
      select.replaceChildren(el('option', { value: '' }, 'Indisponible'));
      info.textContent = e.message;
    }
    return ouverture;
  }

  return { annuler, changerSalle };
})();

/** Actions partagées avec la page Administration pour les réservations d'équipements. */
const ActionsEquipement = (() => {
  const { el, api } = SC;

  async function annuler(r, { parAdmin = false } = {}) {
    const raison = el('textarea', { name: 'raison', maxlength: 500, required: parAdmin || null,
      placeholder: parAdmin ? 'ex. Matériel en maintenance' : 'Facultatif' });
    const consequences = [];
    if (r.statut === 'CONFIRMEE') consequences.push('Les unités réservées seront remises dans le stock disponible.');
    if (parAdmin) consequences.push(r.demandeurNom + ' sera prévenu(e) avec la raison.');
    consequences.push("L'annulation ne peut pas être reprise.");
    return SC.dialogue({
      titre: 'Annuler la réservation de ' + r.quantite + ' × ' + r.equipementNom + ' ?',
      texte: SC.creneau(r.debut, r.fin) + ' · ' + r.motif,
      contenu: el('div', { class: 'stack' },
        el('ul', { class: 'small muted' }, consequences.map(c => el('li', {}, c))),
        el('div', { class: 'field' }, el('label', {}, parAdmin ? "Raison de l'annulation" : 'Raison', raison))),
      bouton: 'Annuler la réservation',
      danger: true,
      onConfirm: async f => {
        const texte = f.raison.value.trim();
        if (parAdmin && !texte) { f.raison.focus(); throw new Error("Indiquez la raison : elle est envoyée au demandeur."); }
        return api('/api/reservations-equipements/' + r.id + '/annulation', { method: 'POST', body: { raison: texte || null } });
      },
    });
  }

  return { annuler };
})();

(async () => {
  const { el, $, api } = SC;
  if (!document.getElementById('a-venir')) return; // fichier chargé par admin.html pour ActionsReservation
  const user = await SC.init('reservations.html', ['STUDENT', 'PROFESSOR']);
  if (!user) return;

  const aVenir = $('#a-venir');
  const historique = $('#historique');
  const alertes = $('#alertes');
  const resasEquipements = $('#resas-equipements');

  function ligne(r, active) {
    const d = SC.date(r.debut);
    const raison = r.statut === 'REFUSEE' ? 'Refusée : ' + r.raisonRefus
      : r.statut === 'ANNULEE' && r.raisonAnnulation ? 'Annulée : ' + r.raisonAnnulation : null;
    return el('li', { class: 'resa', dataset: { cle: 'r' + r.id } },
      el('div', { class: 'date-block', 'aria-hidden': 'true' }, el('span', { class: 'd' }, d.getDate()), el('span', { class: 'm' }, SC.MOIS_COURT[d.getMonth()])),
      el('div', {},
        el('div', { class: 'row' }, el('span', { class: 'title' }, r.salleCode + ' · ' + r.motif), SC.pill(r.statut)),
        el('div', { class: 'meta' }, SC.creneau(r.debut, r.fin), ' · ', SC.TYPES_RESA[r.type], r.groupe ? ' · groupe ' + r.groupe : ''),
        raison ? el('div', { class: 'reason' }, raison) : null),
      active ? el('div', { class: 'resa-actions' },
        el('button', { class: 'btn btn-sm', type: 'button', onclick: async () => { if (await ActionsReservation.changerSalle(r)) { SC.toast('Salle modifiée.'); charger(); } } }, 'Changer de salle'),
        el('button', { class: 'btn btn-danger btn-sm', type: 'button', onclick: async () => { if (await ActionsReservation.annuler(r)) { SC.toast('Réservation annulée.'); charger(); } } }, 'Annuler'))
        : el('span'));
  }

  async function charger() {
    SC.etat(aVenir, 'loading', 'Chargement…');
    try {
      const liste = await api('/api/reservations/mes');
      const now = Date.now();
      const futures = liste.filter(r => SC.date(r.fin).getTime() > now && (r.statut === 'EN_ATTENTE' || r.statut === 'CONFIRMEE'))
        .sort((a, b) => a.debut.localeCompare(b.debut));
      const passees = liste.filter(r => !futures.includes(r)).slice(0, 30);
      if (futures.length) SC.remplir(aVenir, el('ul', { class: 'resa-list' }, futures.map(r => ligne(r, true))));
      else SC.etat(aVenir, 'empty', 'Aucune réservation à venir.', 'Réservez une salle depuis la page Réserver une salle.');
      if (passees.length) SC.remplir(historique, el('ul', { class: 'resa-list' }, passees.map(r => ligne(r, false))));
      else SC.etat(historique, 'empty', 'Aucun historique pour le moment.');
    } catch (e) {
      SC.etat(aVenir, 'error', 'Impossible de charger vos réservations.', e.message);
      historique.replaceChildren();
    }
  }

  async function chargerAlertes() {
    SC.etat(alertes, 'loading', 'Chargement…');
    try {
      const liste = await api('/api/alertes/mes');
      if (!liste.length) {
        SC.etat(alertes, 'empty', 'Aucune alerte active.', 'Sur une salle occupée, choisissez « M’alerter » : vous serez prévenu si elle se libère.');
        return;
      }
      SC.remplir(alertes, el('ul', { class: 'resa-list' }, liste.map(a => el('li', { class: 'resa', dataset: { cle: 'a' + a.id } },
        el('div', { class: 'date-block', 'aria-hidden': 'true' }, el('span', { class: 'd' }, SC.date(a.debut).getDate()), el('span', { class: 'm' }, SC.MOIS_COURT[SC.date(a.debut).getMonth()])),
        el('div', {}, el('div', { class: 'title' }, a.salleCode), el('div', { class: 'meta' }, SC.creneau(a.debut, a.fin))),
        el('div', { class: 'resa-actions' }, el('button', { class: 'btn btn-sm', type: 'button', onclick: async e => {
          try { await SC.occupe(e.currentTarget, () => api('/api/alertes/' + a.id, { method: 'DELETE' })); SC.toast('Alerte supprimée.'); chargerAlertes(); }
          catch (err) { SC.toast(err.message, 'error'); }
        } }, 'Supprimer'))))));
    } catch (e) {
      SC.etat(alertes, 'error', 'Impossible de charger vos alertes.', e.message);
    }
  }

  async function chargerEquipements() {
    if (!resasEquipements) return;
    SC.etat(resasEquipements, 'loading', 'Chargement…');
    try {
      const liste = await api('/api/reservations-equipements/mes');
      if (!liste.length) {
        SC.etat(resasEquipements, 'empty', 'Aucune réservation d’équipement.', 'Réservez un Data Show, des tables ou des bureaux depuis la page Équipements.');
        return;
      }
      const now = Date.now();
      SC.remplir(resasEquipements, el('ul', { class: 'resa-list' }, liste.slice(0, 30).map(r => {
        const d = SC.date(r.debut);
        const active = d.getTime() >= 0 && SC.date(r.fin).getTime() > now && (r.statut === 'EN_ATTENTE' || r.statut === 'CONFIRMEE');
        const raison = r.statut === 'REFUSEE' ? 'Refusée : ' + r.raisonRefus
          : r.statut === 'ANNULEE' && r.raisonAnnulation ? 'Annulée : ' + r.raisonAnnulation : null;
        return el('li', { class: 'resa', dataset: { cle: 'q' + r.id } },
          el('div', { class: 'date-block', 'aria-hidden': 'true' }, el('span', { class: 'd' }, d.getDate()), el('span', { class: 'm' }, SC.MOIS_COURT[d.getMonth()])),
          el('div', {},
            el('div', { class: 'row' }, el('span', { class: 'title' }, r.quantite + ' × ' + r.equipementNom + ' (' + r.equipementCode + ')'), SC.pill(r.statut)),
            el('div', { class: 'meta' }, SC.creneau(r.debut, r.fin), ' · ', r.motif),
            raison ? el('div', { class: 'reason' }, raison) : null),
          active ? el('div', { class: 'resa-actions' },
            el('button', { class: 'btn btn-danger btn-sm', type: 'button', onclick: async () => { if (await ActionsEquipement.annuler(r)) { SC.toast('Réservation annulée.'); chargerEquipements(); } } }, 'Annuler'))
            : el('span'));
      })));
    } catch (e) {
      SC.etat(resasEquipements, 'error', 'Impossible de charger vos réservations d’équipement.', e.message);
    }
  }

  document.addEventListener('sc:notification', () => { charger(); chargerAlertes(); chargerEquipements(); });
  charger();
  chargerAlertes();
  chargerEquipements();
})();
