package fr.atelier.mobile;
public final class AtelierApplication extends android.app.Application {
 @Override public void onCreate(){super.onCreate();PortableRecipes.init(this);SourceReferences.init(this);}
}
