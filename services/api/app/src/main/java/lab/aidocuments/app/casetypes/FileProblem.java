package lab.aidocuments.app.casetypes;

/** A problem in a case-type file, where it is: the line, and the path inside the data. */
public record FileProblem(String file, int line, String path, String message) {

    /** {@code case-types/car-sale/1.yaml:15  /form/0  unknown key "maxLenght" (...)}, as the TypeScript check prints. */
    @Override
    public String toString() {
        return file + ":" + line + "  " + path + "  " + message;
    }
}
