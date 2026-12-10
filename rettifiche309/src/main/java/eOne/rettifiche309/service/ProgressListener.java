package eOne.rettifiche309.service;

/** Messaggi di avanzamento (nella UI vanno nel popup dell'operazione lunga). */
@FunctionalInterface
public interface ProgressListener
{
    void message(String text);

    ProgressListener NONE = text -> { };
}
