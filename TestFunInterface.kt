// Test file for Fun Interface Marker Plugin
// Copy this to your Android Studio project to test the plugin

// 1. This should show a GREEN SQUARE icon with "FI" in the gutter
fun interface OnClickListener {
    fun onClick(message: String)
}

// 2. This should show a GREEN CHECKMARK icon in the gutter (internal function)
internal fun handleClick(message: String) {
    println("Clicked: $message")
}

// 3. Usage examples
class TestClass {

    // Using function reference - handleClick should show implementation icon
    val listener1 = OnClickListener(::handleClick)

    // Using lambda - OnClickListener should show implementations
    val listener2 = OnClickListener { msg ->
        println("Lambda: $msg")
    }

    // Another internal function
    internal fun anotherHandler(message: String) {
        println("Another: $message")
    }

    fun test() {
        // More usage
        val listener3 = OnClickListener(::anotherHandler)
    }
}

// Another fun interface to test
fun interface ValueCallback {
    fun onValue(value: Int)
}

internal fun processValue(value: Int) {
    println("Value: $value")
}

fun main() {
    val callback = ValueCallback(::processValue)
}
