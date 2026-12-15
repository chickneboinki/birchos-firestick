package app.birchos.tv.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import app.birchos.tv.BuildConfig
import app.birchos.tv.EndpointPolicy
import app.birchos.tv.R
import app.birchos.tv.data.Session

class SetupActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Session.restore(this)
        if (Session.isConnected) {
            openBirchActivity()
            return
        }
        setContentView(R.layout.activity_setup)
        val address = findViewById<EditText>(R.id.setup_address)
        address.setText(BuildConfig.BASE_URL)
        val status = findViewById<TextView>(R.id.setup_status)
        status.text = "Use your published site, not the Lovable editor URL."
        findViewById<TextView>(R.id.setup_connect).setOnClickListener {
            runCatching { EndpointPolicy.origin(address.text.toString()) }
                .onSuccess { origin -> Session.connect(this, origin); openBirchActivity() }
                .onFailure { error -> status.text = error.message ?: "Invalid website address" }
        }
        address.requestFocus()
    }

    private fun openBirchActivity() {
        startActivity(Intent(this, BirchActivity::class.java))
        finish()
    }
}
