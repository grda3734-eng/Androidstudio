package com.codebloom.androidstudio.common


sealed interface Outcome<out T> {
    data class Success<T>(val data: T) : Outcome<T>
    data class Error(val throwable: Throwable? = null, val message: String? = null) : Outcome<Nothing>
    data object Loading : Outcome<Nothing>

    companion object {
        fun <T> success(data: T): Outcome<T> = Success(data)
        fun error(message: String?, t: Throwable? = null): Outcome<Nothing> = Error(t, message)
    }
}
