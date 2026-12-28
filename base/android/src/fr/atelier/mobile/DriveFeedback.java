package fr.atelier.mobile;
final class DriveFeedback {
    private DriveFeedback(){}
    static String google(int code){
        switch(code){
            case 7:return "Réseau indisponible pendant la connexion Google (code 7).";
            case 10:return "Google a refusé la configuration de l’application (code 10).";
            case 16:return "Connexion Google annulée (code 16).";
            default:return "Connexion refusée par Google (code "+code+").";
        }
    }
    static String describe(String state){
        if(state==null)return "Vérification Drive non aboutie.";
        if(state.matches("google_[0-9]{1,6}"))return google(Integer.parseInt(state.substring(7)));
        switch(state){
            case "source_absente":return "Archive SRC absente ou en double dans Relais-OPPO.";
            case "empreinte_differente":return "Fichier Drive incohérent. Publication suspendue.";
            case "consentement_annule":return "Autorisation Google non terminée.";
            case "consentement_google":return "Google demande une autorisation supplémentaire.";
            case "ecran_google_indisponible":return "Impossible d’ouvrir l’écran de validation Google.";
            case "portee_manquante":return "Les autorisations Drive demandées n’ont pas toutes été accordées.";
            case "jeton_invalide":return "Google n’a pas fourni d’autorisation Drive valide.";
            case "connexion_google_indisponible":return "Connexion à Google Play services indisponible.";
            case "connexion_requise":return "Google demande de renouveler la connexion.";
            case "api_desactivee":return "Drive 403 · API Google Drive désactivée ou non configurée dans le projet Google Cloud.";
            case "application_non_autorisee":return "Drive 403 · ce fichier n’est pas autorisé pour Atelier.";
            case "portee_insuffisante":return "Drive 403 · autorisations OAuth insuffisantes. Vérifie les accès accordés à Atelier.";
            case "politique_domaine":return "Drive 403 · accès bloqué par les règles du domaine Google.";
            case "droits_insuffisants":return "Drive 403 · accès refusé. Vérifie les droits du compte et de l’application.";
            case "dossier_ou_fichier_introuvable":return "Drive 404 · élément introuvable ou invisible pour ce compte. Ouvre Relais-OPPO dans Drive puis choisis le même compte.";
            case "stockage_plein":return "Stockage Drive plein. Relais en attente.";
            case "quota_temporaire":return "Drive limite temporairement les demandes.";
            case "connexion_temporaire":return "Drive ne répond pas pour le moment.";
            case "dossier_non_prive":return "Le dossier Atelier ne répond pas aux critères de confidentialité.";
            default:return "Vérification Drive non aboutie.";
        }
    }
}
