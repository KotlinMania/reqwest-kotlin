// port-lint: source connect.rs
package io.github.kotlinmania.reqwest.connect.windowsnamedpipe

/**
 * A provider for Windows Named Pipe paths.
 *
 * This trait is sealed. This allows us to expand support in the future
 * by controlling who can implement the trait.
 */
public interface WindowsNamedPipeProvider {
    public fun reqwestWindowsNamedPipePath(arg0: Internal): OsStr
}

public open class Internal {
    public companion object
}

public fun String.reqwestWindowsNamedPipePath(arg0: Internal): OsStr = this

public fun PathBuf.reqwestWindowsNamedPipePath(arg0: Internal): OsStr = this.asRef()

public fun Path.reqwestWindowsNamedPipePath(arg0: Internal): OsStr = this.asRef()

public fun OsString.reqwestWindowsNamedPipePath(arg0: Internal): OsStr = this.asRef()

public fun OsStr.reqwestWindowsNamedPipePath(arg0: Internal): OsStr = this.asRef()
