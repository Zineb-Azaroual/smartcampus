'use strict';

(async () => {
  const { el, $, api } = SC;
  const user = await SC.init('equipements.html');
  if (!user) return;
  const peutReserver = user.role !== 'ADMIN';

  if (peutReserver) {
    $('#lien-mes-resas').classList.remove('hidden');
  } else {
    $('#titre').textContent = 'Équipements';
    $('#sous-titre').textContent = 'Disponibilité du stock sur un créneau. La gestion du catalogue et des demandes se fait dans Administration.';
  }

  const form = $('#filtres');
  const resultats = $('#resultats');
  const disposSeuls = $('#dispos-seuls');
  let derniere = null; // { liste, debut, fin }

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
    if (form.categorie.value) params.set('categorie', form.categorie.value);
    SC.etat(resultats, 'loading', 'Chargement du catalogue…');
    try {
      const liste = await api('/api/equipements?' + params);
      derniere = { liste, debut: c.debut, fin: c.fin };
      dessiner();
    } catch (e) {
      SC.etat(resultats, 'error', 'Recherche impossible.', e.message);
    }
  }

  function dessiner() {
    if (!derniere) return;
    const { liste, debut, fin } = derniere;
    const dispos = liste.filter(eq => eq.disponible).length;
    $('#resume').textContent = dispos + ' équipement' + (dispos > 1 ? 's' : '') + ' disponible' + (dispos > 1 ? 's' : '')
      + ' sur ' + liste.length + ' · ' + SC.creneau(debut, fin);
    const visibles = disposSeuls.checked ? liste.filter(eq => eq.disponible) : liste;
    if (!liste.length && !form.categorie.value) {
      SC.etat(resultats, 'empty', "Aucun équipement n'est encore enregistré.",
        peutReserver ? "Le catalogue est géré par l'administration." : null);
      if (!peutReserver) resultats.firstChild.append(el('a', { href: 'admin.html#equipements' }, 'Ajouter des équipements'));
      return;
    }
    if (!visibles.length) {
      SC.etat(resultats, 'empty', liste.length ? 'Aucun équipement disponible sur ce créneau.' : 'Aucun équipement dans cette catégorie.',
        'Essayez un autre horaire ou changez de catégorie.');
      return;
    }
    const lignes = visibles.map(eq => {
      const badge = eq.disponible
        ? el('span', { class: 'pill ok' }, eq.quantiteDisponible + ' / ' + eq.quantiteTotale + ' dispo')
        : el('span', { class: 'pill muted' }, 'Indisponible (0 / ' + eq.quantiteTotale + ')');
      return el('tr', { class: eq.disponible ? '' : 'is-busy' },
        el('td', { class: 'code' }, eq.code),
        el('td', {}, el('div', { class: 'code' }, eq.nom), eq.description ? el('div', { class: 'small muted' }, eq.description) : null),
        el('td', {}, SC.CATEGORIES_EQUIPEMENT[eq.categorie] || eq.categorieLibelle),
        el('td', { class: 'num' }, eq.quantiteTotale),
        el('td', {}, badge,
          eq.demandesEnAttente ? el('span', { class: 'note' }, eq.demandesEnAttente === 1 ? '1 demande en attente' : eq.demandesEnAttente + ' demandes en attente') : null),
        el('td', { class: 'num' }, actions(eq, debut, fin)));
    });
    resultats.replaceChildren(el('div', { class: 'table-wrap' }, el('table', {},
      el('thead', {}, el('tr', {},
        el('th', {}, 'Code'), el('th', {}, 'Équipement'), el('th', {}, 'Catégorie'),
        el('th', { class: 'num' }, 'Stock'), el('th', {}, 'Disponibilité'),
        el('th', { class: 'num' }, el('span', { class: 'sr-only' }, 'Actions')))),
      el('tbody', {}, lignes))));
  }

  function actions(eq, debut, fin) {
    const voir = el('button', { class: 'btn btn-ghost btn-sm', type: 'button', onclick: () => voirJournee(eq, debut) }, 'Occupation du jour');
    if (!peutReserver) return voir;
    if (SC.date(debut).getTime() <= Date.now()) {
      return el('div', { class: 'row end' }, voir, el('span', { class: 'small muted' }, 'Créneau passé'));
    }
    if (eq.disponible) {
      return el('div', { class: 'row' }, voir,
        el('button', { class: 'btn btn-primary btn-sm', type: 'button', onclick: () => reserver(eq, debut, fin) }, 'Réserver'));
    }
    return el('div', { class: 'row' }, voir, el('span', { class: 'small muted' }, 'Stock épuisé'));
  }

  async function listeOccupation(eq, jourIso) {
    const liste = el('ul', { class: 'occupation' }, el('li', { class: 'muted loading' }, 'Chargement'));
    try {
      const occ = await api('/api/equipements/' + eq.id + '/occupation?jour=' + jourIso);
      liste.replaceChildren(...(occ.length ? occ.map(o => el('li', {},
        el('strong', {}, SC.heure(SC.date(o.debut)) + ' – ' + SC.heure(SC.date(o.fin))),
        el('span', {}, o.quantite + ' unité' + (o.quantite > 1 ? 's' : '')),
        o.statut === 'EN_ATTENTE' ? el('span', { class: 'pill warn' }, 'demande en attente') : null))
        : [el('li', { class: 'muted' }, 'Aucune réservation ce jour-là.')]));
    } catch (e) {
      liste.replaceChildren(el('li', { class: 'alert alert-error' }, e.message));
    }
    return liste;
  }

  async function voirJournee(eq, debut) {
    const jourIso = debut.slice(0, 10);
    await SC.dialogue({
      titre: eq.nom + ' (' + eq.code + ') · ' + SC.jour(SC.date(jourIso)),
      texte: (SC.CATEGORIES_EQUIPEMENT[eq.categorie] || eq.categorieLibelle) + ' · Stock total : ' + eq.quantiteTotale,
      contenu: await listeOccupation(eq, jourIso),
      bouton: 'Fermer',
    });
  }

  async function reserver(eq, debut, fin) {
    const estProf = user.role === 'PROFESSOR';
    const qteInput = el('input', {
      id: 'quantite', name: 'quantite', type: 'number', min: 1, max: eq.quantiteDisponible,
      value: 1, inputmode: 'numeric', required: true,
    });
    const motifInput = el('textarea', {
      id: 'motif', name: 'motif', maxlength: 500, required: true,
      placeholder: estProf ? 'ex. Soutenance / TP électronique' : 'ex. Stand du club informatique',
    });
    const contenu = el('div', { class: 'stack' },
      el('div', { class: 'field' },
        el('label', { for: 'quantite' }, 'Quantité (max. ' + eq.quantiteDisponible + ' disponible' + (eq.quantiteDisponible > 1 ? 's' : '') + ')'),
        qteInput),
      el('div', { class: 'field' },
        el('label', { for: 'motif' }, 'Motif de la réservation'),
        motifInput),
      el('div', { class: 'field' },
        el('span', { class: 'label' }, 'Déjà réservé ce jour-là'),
        await listeOccupation(eq, debut.slice(0, 10))),
      estProf ? null : el('p', { class: 'alert alert-info' }, "Votre demande sera envoyée à l'administration. Vous serez notifié de sa réponse."),
      eq.demandesEnAttente ? el('p', { class: 'small muted' },
        (eq.demandesEnAttente === 1 ? 'Une demande étudiante est' : eq.demandesEnAttente + ' demandes étudiantes sont')
        + ' déjà en attente sur ce créneau.') : null);

    let conflit = false;
    const ok = await SC.dialogue({
      titre: 'Réserver : ' + eq.nom,
      texte: SC.creneau(debut, fin),
      contenu,
      bouton: estProf ? 'Réserver' : 'Envoyer la demande',
      onConfirm: async f => {
        const quantite = Number(f.quantite.value);
        if (!Number.isInteger(quantite) || quantite < 1 || quantite > eq.quantiteDisponible) {
          f.quantite.focus();
          throw new Error('Choisissez une quantité entre 1 et ' + eq.quantiteDisponible + '.');
        }
        const motif = f.motif.value.trim();
        if (!motif) { f.motif.setAttribute('aria-invalid', 'true'); f.motif.focus(); throw new Error('Indiquez le motif.'); }
        try {
          return await api('/api/reservations-equipements', {
            method: 'POST',
            body: { equipementId: eq.id, quantite, debut, fin, motif },
          });
        } catch (e) {
          if (e.status === 409) {
            conflit = true;
            rechercher();
            throw new Error(e.message + ' La disponibilité a été mise à jour.');
          }
          throw e;
        }
      },
    });
    if (ok) {
      SC.toast(ok.statut === 'CONFIRMEE'
        ? ok.quantite + ' × ' + eq.nom + ' réservé(s).'
        : 'Demande envoyée, en attente de validation.');
      rechercher();
    } else if (conflit) {
      rechercher();
    }
  }

  form.addEventListener('submit', e => { e.preventDefault(); rechercher(); });
  disposSeuls.addEventListener('change', dessiner);
  document.addEventListener('sc:notification', e => {
    if (e.detail.type && e.detail.type.endsWith('_EQUIPEMENT')) rechercher();
  });
  rechercher();
})();
