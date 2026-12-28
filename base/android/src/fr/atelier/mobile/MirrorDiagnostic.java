package fr.atelier.mobile;
import java.io.IOException;
/** Only EngineRun's fixed labels, numeric exit code and marker count. No raw output. */
final class MirrorDiagnostic extends IOException {
    final String detail;
    MirrorDiagnostic(EngineRun run){super("Moteur · AGP "+run.label());detail=from(run);}
    MirrorDiagnostic(EngineRun run,boolean self){super("Moteur · AGP "+run.label());detail=safe(run.label()+(run.lastTask().isEmpty()?"":" · tâche "+run.lastTask())+" · jalons "+run.markerCount()+"/4");}
    static String from(EngineRun run){return safe(run.label()+" · jalons "+run.markerCount()+"/4");}
    static String safe(Object value){
        if(!(value instanceof String))return "";
        String s=(String)value;
        return s.length()<=220&&s.matches("[\\p{L}0-9 ·-]+ · jalons [0-4]/4")?s:"";
    }
}
