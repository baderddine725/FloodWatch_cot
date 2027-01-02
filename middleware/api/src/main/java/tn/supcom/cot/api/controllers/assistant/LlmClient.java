/*
 * ============================================================================
 *  Module    : Cloud of Things – FloodWatch (Sup'Com 2026-2027)
 *  Couche    : api – back-end
 *  Fichier   : LlmClient.java
 *  Équipe    : FloodWatch (Guesmi Baderddine, Ksontini Amine, Kamoun Ahmed)
 *  Auteur    : Ksontini Amine (avec l'aide de Claude, voir ATTRIBUTION.md)
 *  Créé le   : 2027-01-02          Modifié le : 2027-01-02
 *  Version   : 1.0
 * ============================================================================
 */
package tn.supcom.cot.api.controllers.assistant;

/** Fournisseur d'IA générative. Le reste de l'assistant ne dépend pas de celui qui est choisi. */
public interface LlmClient {
    /** Échec d'un appel. Le message est court, sans donnée envoyée ni clé : il est enregistré dans le journal. */
    class LlmException extends Exception {
        public LlmException(String reason) {
            super(reason);
        }
    }

    /** @return vrai si une clé est configurée */
    boolean configured();

    /** @return le modèle utilisé */
    String model();

    /**
     * Demande un texte.
     *
     * @param instructions consignes fixes
     * @param data         données à décrire
     * @throws LlmException si le service refuse, échoue, tarde ou ne termine pas sa réponse
     */
    String write(String instructions, String data) throws LlmException;
}
