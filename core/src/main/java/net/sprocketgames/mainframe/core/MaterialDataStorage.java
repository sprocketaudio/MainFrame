package net.sprocketgames.mainframe.core;

/** Transactions are held on the server thread and are rebuilt after a restart. */
public interface MaterialDataStorage {
    enum Kind { FAMILY, MATERIAL, LEGACY }
    record Signature(Kind kind,String id){
        public Signature{
            java.util.Objects.requireNonNull(kind);
            if(id==null || id.isEmpty() || id.length()>256 || id.startsWith("#"))
                throw new IllegalArgumentException("Invalid signature ID");
        }
    }

    interface Reservation extends AutoCloseable {
        @Override void close();
    }

    int used();
    int free();
    int count(Signature id);
    Reservation reserve(Signature id, int count);
    boolean delete(Reservation input);
    boolean exchange(Reservation input, Signature output, int count, int size);
    boolean move(Reservation input, MaterialDataStorage destination);
}
