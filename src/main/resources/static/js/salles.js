'use strict';

(async () => {
  const { el, $, api } = SC;
  const user = await SC.init('salles.html');
  if (!user) return;
  const peutReserver = user.role !== 'ADMIN';

  if (!peutReserver) {
    $('#titre').textContent = 'Salles';
    $('#sous-titre').textContent = 'Chaque ligne montre la journée d’une salle. La gestion se fait dans Administration.';
  }

  const form = $('#filtres');
  const resultats = $('#resultats');
  const libresSeules = $('#libres-seules');
  let derniere = null; // { salles, occupations, debut, fin }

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
      const [salles, occupations] = await Promise.all([api('/api/salles?' + params), api('/api/salles/occupations?jour=' + form.jour.value)]);
      derniere = { salles, occupations, debut: c.debut, fin: c.fin };
      dessiner();
    } catch (e) {
      SC.etat(resultats, 'error', 'Recherche impossible.', e.message);
    }
  }

  function dessiner() {
    if (!derniere) return;
    const { salles, occupations, debut, fin } = derniere;
    const libres = salles.filter(s => s.disponible).length;
    $('#resume').textContent = !salles.length ? 'Aucune salle' : libres + ' salle' + (libres > 1 ? 's' : '') + ' libre' + (libres > 1 ? 's' : '')
      + ' sur ' + salles.length + ', ' + SC.creneau(debut, fin);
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
    // Groupées par département, dans l'ordre des codes (A, B, C…) ; les espaces communs (amphis) en dernier
    const groupes = new Map();
    visibles.forEach(s => {
      const cle = s.departementNom || '';
      if (!groupes.has(cle)) groupes.set(cle, []);
      groupes.get(cle).push(s);
    });
    const cles = [...groupes.keys()].sort((a, b) => !a - !b);
    SC.remplir(resultats, [el('div', { class: 'board' }, echelle(debut),
      cles.map(cle => [el('h3', { dataset: { cle: 'g' + cle } }, cle || 'Espaces communs'), groupes.get(cle).map(s => ligne(s, occupations[s.id] || [], debut, fin))])),
    el('div', { class: 'legend' },
      el('span', {}, el('i', { class: 'legend-choix' }), 'Votre créneau'),
      el('span', {}, el('i', { class: 'legend-pris' }), 'Réservée'),
      el('span', {}, el('i', { class: 'legend-demande' }), 'Demande en attente'))]);
  }

  /** Bloc placé sur la journée : left et width en % (posés par script, la CSP interdit l'attribut style). */
  function bloc(classe, cle, debut, fin, texte) {
    const jourIso = derniere.debut.slice(0, 10);
    const a = SC.position(SC.date(debut), jourIso), b = SC.position(SC.date(fin), jourIso);
    if (b <= a) return null;
    const n = el('span', { class: classe, dataset: { cle } }, texte);
    n.style.left = a + '%';
    n.style.width = (b - a) + '%';
    return n;
  }

  function maintenantSur(debut) {
    const now = new Date();
    if (SC.isoJour(now) !== debut.slice(0, 10)) return null;
    const x = SC.position(now, debut.slice(0, 10));
    if (x <= 0 || x >= 100) return null;
    const n = el('span', { class: 'now', title: 'Maintenant' });
    n.style.left = x + '%';
    return n;
  }

  function echelle(debut) {
    const { debut: h0, fin: h1 } = SC.PLAGE;
    const heures = [];
    for (let h = h0; h <= h1; h += 2) {
      const n = el('span', {}, h + ' h');
      n.style.left = ((h - h0) / (h1 - h0) * 100) + '%';
      heures.push(n);
    }
    return el('div', { class: 'board-scale', 'aria-hidden': 'true' }, el('div', { class: 'hours-x' }, heures, maintenantSur(debut)));
  }

  function ligne(s, occ, debut, fin) {
    const heures = o => SC.heure(SC.date(o.debut)) + '–' + SC.heure(SC.date(o.fin));
    const resume = occ.length
      ? occ.map(o => (o.statut === 'EN_ATTENTE' ? 'demande en attente ' : 'réservée ') + heures(o)).join(', ')
      : 'aucune réservation ce jour-là';
    return el('div', { class: 'room' + (s.disponible ? '' : ' is-busy'), dataset: { cle: 's' + s.id } },
      el('div', { class: 'room-id' },
        el('button', { class: 'link', type: 'button', title: 'Voir la journée', onclick: () => voirJournee(s, debut) }, s.code),
        el('span', {}, s.capacite + ' places' + (s.type === 'SALLE_INFO' ? ', informatique' : ''))),
      el('div', { class: 'track', role: 'img', 'aria-label': s.code + ' : ' + resume },
        occ.map(o => bloc(o.statut === 'EN_ATTENTE' ? 'demande' : 'pris', [s.id, o.statut, o.debut, o.fin].join('|'), o.debut, o.fin,
          occ.some(x => x !== o && x.debut < o.fin && x.fin > o.debut) ? '' : heures(o))),
        bloc('choix', 'c' + s.id, debut, fin), maintenantSur(debut)),
      el('div', { class: 'room-act' }, actions(s, debut, fin)));
  }

  function actions(salle, debut, fin) {
    if (!peutReserver) return salle.disponible ? el('span', { class: 'pill ok' }, 'Libre') : el('span', { class: 'pill muted' }, 'Occupée');
    if (SC.date(debut).getTime() <= Date.now()) return 'Créneau passé';
    if (salle.disponible) {
      return el('button', { class: 'btn btn-soft btn-sm', type: 'button', 'aria-label': 'Réserver ' + salle.code, onclick: () => reserver(salle, debut, fin) }, 'Réserver');
    }
    return ['Occupée', el('button', { class: 'btn btn-sm', type: 'button', 'aria-label': 'M’alerter si ' + salle.code + ' se libère', onclick: e => alerter(salle, debut, fin, e.currentTarget) }, 'M’alerter')];
  }

  async function listeOccupation(salle, jourIso) {
    const liste = el('ul', { class: 'occupation' }, el('li', { class: 'muted' }, 'Chargement…'));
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
      info: true,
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

  async function alerter(salle, debut, fin, bouton) {
    const ok = await SC.dialogue({
      titre: 'Être prévenu si ' + salle.code + ' se libère',
      texte: 'Vous recevrez une notification si la salle devient libre ' + SC.creneau(debut, fin) + '.',
      bouton: 'Me prévenir',
      onConfirm: () => api('/api/salles/' + salle.id + '/alertes', { method: 'POST', body: { debut, fin } }),
    });
    if (!ok) return;
    SC.toast('Alerte enregistrée. Retrouvez-la dans Mes réservations.');
    bouton.disabled = true;
    SC.libelle(bouton, 'Alerte activée');
  }

  form.addEventListener('submit', e => { e.preventDefault(); rechercher(); });
  libresSeules.addEventListener('change', dessiner);
  document.addEventListener('sc:notification', e => {
    if (e.detail.type === 'SALLE_DISPONIBLE') rechercher();
  });
  rechercher();
})();
