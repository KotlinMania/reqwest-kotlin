// port-lint: source connect.rs
package io.github.kotlinmania.reqwest.connect.uds

/**
 * A provider for Unix Domain Socket paths.
 *
 * This trait is sealed. This allows us expand the support in the future
 * by controlling who can implement the trait.
 *
 * It's available in the docs to see what type may be passed in.
 */
public interface UnixSocketProvider {
    public fun reqwestUdsPath(arg0: Internal): Path
}

public open class Internal {
    public companion object
}

public fun String.reqwestUdsPath(arg0: Internal): Path = this

public fun Path.reqwestUdsPath(arg0: Internal): Path = this.asRef()

public fun PathBuf.reqwestUdsPath(arg0: Internal): Path = this.asRef()
