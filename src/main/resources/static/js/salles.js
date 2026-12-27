'use strict';

(async () => {
  const { el, $, api } = SC;
  const user = await SC.init('salles.html');
  if (!user) return;
  const peutReserver = user.role !== 'ADMIN';

  if (!peutReserver) {
    $('#titre').textContent = 'Salles';
    $('#sous-titre').textContent = 'Disponibilité des salles sur un créneau. La gestion se fait dans Administration.';
  }

  const form = $('#filtres');
  const resultats = $('#resultats');
  const libresSeules = $('#libres-seules');
  let derniere = null; // { salles, debut, fin }

  // Créneau par défaut : la prochaine heure pleine, pour 2 h (demain si la journée est finie)
  const maintenant = new Date();
  const depart = new Date(maintenant);
  depart.setMinutes(0, 0, 0);
  depart.setHours(depart.getHours() + 1);
  if (depart.getHours() >= 18 || depart.getHours() < 8) {
    if (depart.getHours() >= 18) depart.setDate(depart.getDate() + 1);
    depart.setHours(10);
  }
  form.jour.value = SC.isoJour(depart);
  form.de.value = SC.heure(depart);
  form.a.value = SC.heure(new Date(depart.getTime() + 2 * 3600000));
  form.jour.min = SC.isoJour(maintenant);

  try {
    const deps = await api('/api/departements');
    form.departement.append(...deps.map(d => el('option', { value: d.id }, d.nom)));
  } catch (e) {
    SC.toast('Départements indisponibles : ' + e.message, 'error');
  }

  function creneauSaisi() {
    const debut = form.jour.value + 'T' + form.de.value;
    const fin = form.jour.value + 'T' + form.a.value;
    if (!form.jour.value || !form.de.value || !form.a.value) return { erreur: 'Indiquez le jour et les heures.' };
    if (fin <= debut) return { erreur: "L'heure de fin doit être après l'heure de début." };
    return { debut, fin };
  }

  async function rechercher() {
    const c = creneauSaisi();
    if (c.erreur) { SC.etat(resultats, 'error', c.erreur); return; }
    const params = new URLSearchParams({ debut: c.debut, fin: c.fin });
    if (form.type.value) params.set('type', form.type.value);
    if (form.departement.value) params.set('departementId', form.departement.value);
    if (form.capacite.value) params.set('capaciteMin', form.capacite.value);
    SC.etat(resultats, 'loading', 'Recherche des salles…');
    try {
      const salles = await api('/api/salles?' + params);
      derniere = { salles, debut: c.debut, fin: c.fin };
      dessiner();
    } catch (e) {
      SC.etat(resultats, 'error', 'Recherche impossible.', e.message);
    }
  }

  function dessiner() {
    if (!derniere) return;
    const { salles, debut, fin } = derniere;
    const libres = salles.filter(s => s.disponible).length;
    $('#resume').textContent = libres + ' salle' + (libres > 1 ? 's' : '') + ' libre' + (libres > 1 ? 's' : '')
      + ' sur ' + salles.length + ' · ' + SC.creneau(debut, fin);
    const visibles = libresSeules.checked ? salles.filter(s => s.disponible) : salles;
    const filtre = form.type.value || form.departement.value || form.capacite.value;
    if (!salles.length && !filtre) {
      SC.etat(resultats, 'empty', "Aucune salle n'est encore enregistrée.",
        peutReserver ? "Les salles sont ajoutées par l'administration." : null);
      if (!peutReserver) resultats.firstChild.append(el('a', { href: 'admin.html#salles' }, 'Ajouter des salles'));
      return;
    }
    if (!visibles.length) {
      SC.etat(resultats, 'empty', salles.length ? 'Aucune salle libre sur ce créneau.' : 'Aucune salle ne correspond aux filtres.',
        'Essayez un autre horaire ou retirez un filtre.');
      return;
    }
    const lignes = visibles.map(s => el('tr', { class: s.disponible ? '' : 'is-busy' },
      el('td', { class: 'code' }, s.code),
      el('td', {}, SC.TYPES_SALLE[s.type]),
      el('td', {}, s.departementNom || '—'),
      el('td', { class: 'num' }, s.capacite),
      el('td', {}, s.disponible ? el('span', { class: 'pill ok' }, 'Libre') : el('span', { class: 'pill muted' }, 'Occupée'),
        s.disponible && s.demandesEnAttente ? el('span', { class: 'note' }, s.demandesEnAttente === 1 ? '1 demande en attente' : s.demandesEnAttente + ' demandes en attente') : null),
      el('td', { class: 'num' }, actions(s, debut, fin))));
    resultats.replaceChildren(el('div', { class: 'table-wrap' }, el('table', {},
      el('thead', {}, el('tr', {}, el('th', {}, 'Salle'), el('th', {}, 'Type'), el('th', {}, 'Département'),
        el('th', { class: 'num' }, 'Places'), el('th', {}, 'Disponibilité'), el('th', { class: 'num' }, el('span', { class: 'sr-only' }, 'Actions')))),
      el('tbody', {}, lignes))));
  }

  function actions(salle, debut, fin) {
    const voir = el('button', { class: 'btn btn-ghost btn-sm', type: 'button', onclick: () => voirJournee(salle, debut) }, 'Occupation du jour');
    if (!peutReserver) return voir;
    if (SC.date(debut).getTime() <= Date.now()) {
      return el('div', { class: 'row end' }, voir, el('span', { class: 'small muted' }, 'Créneau passé'));
    }
    if (salle.disponible) {
      return el('div', { class: 'row' }, voir,
        el('button', { class: 'btn btn-primary btn-sm', type: 'button', onclick: () => reserver(salle, debut, fin) }, 'Réserver'));
    }
    return el('div', { class: 'row' }, voir,
      el('button', { class: 'btn btn-sm', type: 'button', onclick: () => alerter(salle, debut, fin) }, 'Me prévenir si elle se libère'));
  }

  async function listeOccupation(salle, jourIso) {
    const liste = el('ul', { class: 'occupation' }, el('li', { class: 'muted loading' }, 'Chargement'));
    try {
      const occ = await api('/api/salles/' + salle.id + '/occupation?jour=' + jourIso);
      liste.replaceChildren(...(occ.length ? occ.map(o => el('li', {},
        el('strong', {}, SC.heure(SC.date(o.debut)) + ' – ' + SC.heure(SC.date(o.fin))),
        el('span', {}, SC.TYPES_RESA[o.type]),
        o.statut === 'EN_ATTENTE' ? el('span', { class: 'pill warn' }, 'demande en attente') : null))
        : [el('li', { class: 'muted' }, 'Aucune réservation ce jour-là.')]));
    } catch (e) {
      liste.replaceChildren(el('li', { class: 'alert alert-error' }, e.message));
    }
    return liste;
  }

  async function voirJournee(salle, debut) {
    const jourIso = debut.slice(0, 10);
    await SC.dialogue({
      titre: salle.code + ' · ' + SC.jour(SC.date(jourIso)),
      texte: SC.TYPES_SALLE[salle.type] + ' · ' + salle.capacite + ' places',
      contenu: await listeOccupation(salle, jourIso),
      bouton: 'Fermer',
    });
  }

  async function reserver(salle, debut, fin) {
    const estProf = user.role === 'PROFESSOR';
    const typeChoix = estProf
      ? el('div', { class: 'field' }, el('span', { class: 'label' }, 'Type de réservation'),
        el('div', { class: 'radio-row', role: 'radiogroup' },
          el('label', {}, el('input', { type: 'radio', name: 'type', value: 'COURS', checked: true }), 'Cours'),
          el('label', {}, el('input', { type: 'radio', name: 'type', value: 'EVENEMENT' }), 'Événement')))
      : null;
    const groupe = el('div', { class: 'field' + (estProf ? '' : ' hidden') },
      el('label', { for: 'groupe' }, "Groupe d'étudiants"),
      el('input', { id: 'groupe', name: 'groupe', maxlength: 50, placeholder: 'ex. INFO-2' }),
      el('span', { class: 'hint' }, 'Le cours apparaîtra dans leur emploi du temps.'));
    const motif = el('div', { class: 'field' },
      el('label', { for: 'motif' }, estProf ? 'Intitulé ou motif' : "Motif de l'événement"),
      el('textarea', { id: 'motif', name: 'motif', maxlength: 500, required: true,
        placeholder: estProf ? 'ex. Cours : Bases de données' : 'ex. Réunion du club informatique' }));
    const contenu = el('div', { class: 'stack' },
      typeChoix, groupe, motif,
      el('div', { class: 'field' }, el('span', { class: 'label' }, 'Déjà réservé ce jour-là'), await listeOccupation(salle, debut.slice(0, 10))),
      estProf ? null : el('p', { class: 'alert alert-info' }, "Votre demande sera envoyée à l'administration. Vous serez notifié de sa réponse."),
      !estProf && salle.demandesEnAttente ? el('p', { class: 'small muted' },
        (salle.demandesEnAttente === 1 ? 'Une demande vise' : salle.demandesEnAttente + ' demandes visent')
        + " déjà cette salle sur ce créneau. L'administration n'en retiendra qu'une ; les autres seront refusées automatiquement.") : null,
      estProf && salle.demandesEnAttente ? el('p', { class: 'small muted' },
        (salle.demandesEnAttente === 1 ? 'Une demande étudiante est en attente' : salle.demandesEnAttente + ' demandes étudiantes sont en attente')
        + ' sur ce créneau : votre réservation passe en priorité et les demandeurs seront prévenus.') : null);
    if (estProf) {
      contenu.addEventListener('change', e => {
        if (e.target.name === 'type') groupe.classList.toggle('hidden', e.target.value !== 'COURS');
      });
    }

    let conflit = false;
    const ok = await SC.dialogue({
      titre: 'Réserver ' + salle.code,
      texte: SC.creneau(debut, fin),
      contenu,
      bouton: estProf ? 'Réserver la salle' : 'Envoyer la demande',
      onConfirm: async f => {
        const type = estProf ? f.querySelector('input[name=type]:checked').value : 'EVENEMENT';
        const texteMotif = f.motif.value.trim();
        if (!texteMotif) { f.motif.setAttribute('aria-invalid', 'true'); f.motif.focus(); throw new Error('Indiquez le motif.'); }
        const g = f.groupe.value.trim();
        if (type === 'COURS' && !g) { f.groupe.focus(); throw new Error("Indiquez le groupe d'étudiants concerné."); }
        try {
          return await api('/api/reservations', { method: 'POST', body: { salleId: salle.id, debut, fin, type, motif: texteMotif, groupe: g || null } });
        } catch (e) {
          if (e.status === 409) {
            conflit = true;
            rechercher();
            throw new Error(e.message.includes('déjà réservée') ? e.message + ' La liste des salles a été mise à jour.' : e.message);
          }
          throw e;
        }
      },
    });
    if (ok) {
      SC.toast(ok.statut === 'CONFIRMEE' ? 'Salle ' + salle.code + ' réservée.' : 'Demande envoyée, en attente de validation.');
      rechercher();
    } else if (conflit) {
      rechercher();
    }
  }

  async function alerter(salle, debut, fin) {
    const ok = await SC.dialogue({
      titre: 'Être prévenu si ' + salle.code + ' se libère',
      texte: 'Vous recevrez une notification si la salle devient libre ' + SC.creneau(debut, fin) + '.',
      bouton: 'Me prévenir',
      onConfirm: () => api('/api/salles/' + salle.id + '/alertes', { method: 'POST', body: { debut, fin } }),
    });
    if (ok) SC.toast('Alerte enregistrée. Retrouvez-la dans Mes réservations.');
  }

  form.addEventListener('submit', e => { e.preventDefault(); rechercher(); });
  libresSeules.addEventListener('change', dessiner);
  document.addEventListener('sc:notification', e => {
    if (e.detail.type === 'SALLE_DISPONIBLE') rechercher();
  });
  rechercher();
})();
