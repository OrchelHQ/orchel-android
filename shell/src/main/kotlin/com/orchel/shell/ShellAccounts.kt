package com.orchel.shell

/**
 * The accounts of an app that has them (backend-sign-in), given by the host to the shell; the same
 * session goes to the transport. The core's, where the shell's account requests now run.
 */
typealias ShellAccounts = com.orchel.core.shell.ShellAccounts

/** What a surface can show of the account; the core's [com.orchel.core.shell.AccountView]. */
typealias AccountView = com.orchel.core.shell.AccountView
