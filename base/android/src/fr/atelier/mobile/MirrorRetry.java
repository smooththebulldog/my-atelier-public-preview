package fr.atelier.mobile;
/** Accept a fresh explicit ticket after a *reported* pre-signing failure only. */
final class MirrorRetry {
    static final String SQL="SELECT count(*) FROM jobs j WHERE j.project=? AND j.sha=? AND (j.state IN ('queued','held','running','published') OR (j.state='reconcile' AND NOT (EXISTS (SELECT 1 FROM ack_ids WHERE ticket='reason:'||j.id AND file=j.id||'-compilation') AND EXISTS (SELECT 1 FROM ack_ids WHERE ticket='result:'||j.id) AND NOT EXISTS (SELECT 1 FROM ack_ids WHERE ticket IN ('apk:'||j.id,'backup-apk:'||j.id)))))";
    private MirrorRetry(){}
}
