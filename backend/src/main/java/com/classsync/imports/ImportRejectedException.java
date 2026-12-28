package com.classsync.imports;

import java.util.List;

/** The file has problems the user can fix. Unchecked, so throwing it rolls the import transaction back. */
public class ImportRejectedException extends RuntimeException {

    private final List<RowError> errors;

    public ImportRejectedException(List<RowError> errors) {
        super(errors.size() == 1 ? "1 problem found. Nothing was imported."
                : errors.size() + " problems found. Nothing was imported.");
        this.errors = List.copyOf(errors);
    }

    public List<RowError> errors() {
        return errors;
    }
}
