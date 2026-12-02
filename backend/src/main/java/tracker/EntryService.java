package tracker;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

// A missing number arrives as null. Zero means the operator actually entered 0.
record Input(String machineId, String shiftDate, Integer hour, Integer producedQty, Integer rejectedQty) {}
// Each saved entry keeps its ID even if the operator changes the hour.
record Entry(String entryId, String machineId, String shiftDate, int hour, int producedQty, int rejectedQty) {}
// Keep the error message and status code together so the browser can explain what went wrong.
class Problem extends RuntimeException {
    final int status;
    Problem(int status, String message) { super(message); this.status = status; }
    static Problem duplicate() { return new Problem(409, "An entry already exists for this machine, date and hour."); }
}
// The app stores entries in DynamoDB. Tests can use a small in-memory store with the same methods.
interface Store {
    List<Entry> list(String machine, String date);
    void create(Entry entry);
    void replace(Entry entry);
    void delete(String id);
}
class EntryService {
    private final Store store;
    EntryService(Store store) { this.store = store; }
    // Check the machine and date before looking up or saving entries.
    void validateFilter(String machine, String date) {
        if (machine == null || !Set.of("IMM-01","IMM-02","IMM-03").contains(machine))
            throw new Problem(400, "Choose a valid machine.");
        try {
            if (date == null || !date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new Problem(400,"Use a YYYY-MM-DD shift date.");
            // A date can look right and still be impossible, like February 30.
            LocalDate.parse(date);
        } catch (DateTimeParseException e) { throw new Problem(400,"Invalid shift date."); }
    }
    List<Entry> list(String machine, String date) { validateFilter(machine,date); return store.list(machine,date); }
    // Run the same checks when adding or editing an entry.
    Entry save(String id, Input in) {
        if (in == null) throw new Problem(400,"Provide an entry.");
        validateFilter(in.machineId(),in.shiftDate());
        if (in.hour()==null || in.hour()<0 || in.hour()>23) throw new Problem(400,"Hour must be 0 to 23.");
        if (in.producedQty()==null || in.rejectedQty()==null || in.producedQty()<0 || in.rejectedQty()<0)
            throw new Problem(400,"Quantities must be nonnegative integers.");
        if (in.rejectedQty()>in.producedQty()) throw new Problem(400,"Rejected quantity exceeds produced quantity.");
        // Give each new entry an ID. Keep its original ID when editing.
        Entry entry = new Entry(id==null ? UUID.randomUUID().toString() : id,in.machineId(),in.shiftDate(),in.hour(),in.producedQty(),in.rejectedQty());
        if (id==null) store.create(entry); else store.replace(entry);
        return entry;
    }
    void delete(String id) { store.delete(id); }
}
