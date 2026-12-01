package javax.lang.model.type

/**
 * Stub javax.lang.model.type.TypeMirror
 */
interface TypeMirror {
    fun getKind(): TypeKind
}

enum class TypeKind {
    BOOLEAN, BYTE, SHORT, INT, LONG, CHAR, FLOAT, DOUBLE,
    VOID, NONE, NULL, ARRAY, DECLARED, ERROR, TYPEVAR,
    WILDCARD, PACKAGE, EXECUTABLE, OTHER, UNION, INTERSECTION
}
