package android.os;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Set;
/** Host-only container for the production codecs, not an Android parcel implementation. */
public final class Bundle {
    private final HashMap<String,Object> values = new HashMap<>();
    public void putString(String k,String v) { values.put(k,v); }
    public String getString(String k) { return (String)values.get(k); }
    public String getString(String k,String d) { String v=getString(k);return v==null?d:v; }
    public void putInt(String k,int v) { values.put(k,v); }
    public int getInt(String k) { return getInt(k,0); }
    public int getInt(String k,int d) { return (Integer)values.getOrDefault(k,d); }
    public void putBoolean(String k,boolean v) { values.put(k,v); }
    public boolean getBoolean(String k) { return (Boolean)values.getOrDefault(k,false); }
    public void putBundle(String k,Bundle v) { values.put(k,v); }
    public Bundle getBundle(String k) { return (Bundle)values.get(k); }
    public <T> void putParcelableArrayList(String k,ArrayList<T> v) { values.put(k,v); }
    @SuppressWarnings("unchecked") public <T> ArrayList<T> getParcelableArrayList(String k) { return (ArrayList<T>)values.get(k); }
    public Set<String> keySet() { return values.keySet(); }
    public Object get(String k) { return values.get(k); }
}
