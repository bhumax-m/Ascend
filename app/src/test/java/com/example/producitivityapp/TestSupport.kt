package com.example.producitivityapp

/**
 * Each Robolectric test gets its own Application, but the view model factory remembers the first one
 * it ever saw. Forget it, so a test that opens the real app reads its own save.
 */
internal fun freshViewModels() {
    val f = Class.forName("androidx.lifecycle.ViewModelProvider\$AndroidViewModelFactory").getDeclaredField("_instance")
    f.isAccessible = true
    f.set(null, null)
}
