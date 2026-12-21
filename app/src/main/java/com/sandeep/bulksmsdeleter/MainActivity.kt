package com.sandeep.bulksmsdeleter

import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var listView: ListView
    private lateinit var statusText: TextView
    private val smsIds = mutableListOf<String>()
    private val smsLabels = mutableListOf<String>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }

        statusText = TextView(this).apply {
            text = "Step 1: Set as Default SMS app to delete messages."
            textSize = 14f
        }

        val btnDefault = Button(this).apply {
            text = "1. Set as Default SMS App"
            setOnClickListener { requestDefaultSmsRole() }
        }

        val btnLoad = Button(this).apply {
            text = "2. Load SMS Messages"
            setOnClickListener { loadSmsMessages() }
        }

        val btnSelectAll = Button(this).apply {
            text = "Select / Unselect All"
            setOnClickListener {
                val allChecked = (0 until listView.count).all { listView.isItemChecked(it) }
                for (i in 0 until listView.count) {
                    listView.setItemChecked(i, !allChecked)
                }
            }
        }

        val btnDelete = Button(this).apply {
            text = "3. Delete Selected SMS"
            setOnClickListener { deleteSelectedSms() }
        }

        listView = ListView(this).apply {
            choiceMode = ListView.CHOICE_MODE_MULTIPLE
        }

        layout.addView(statusText)
        layout.addView(btnDefault)
        layout.addView(btnLoad)
        layout.addView(btnSelectAll)
        layout.addView(btnDelete)
        layout.addView(listView, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        setContentView(layout)
    }

    private fun requestDefaultSmsRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleManager = getSystemService(RoleManager::class.java)
            if (roleManager.isRoleAvailable(RoleManager.ROLE_SMS) &&
                !roleManager.isRoleHeld(RoleManager.ROLE_SMS)
            ) {
                startActivityForResult(roleManager.createRequestRoleIntent(RoleManager.ROLE_SMS), 1001)
            } else {
                statusText.text = "Already set as Default SMS app!"
            }
        } else {
            val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
            intent.putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName)
            startActivity(intent)
        }
    }

    private fun loadSmsMessages() {
        smsIds.clear()
        smsLabels.clear()
        val cursor = contentResolver.query(
            Telephony.Sms.CONTENT_URI,
            arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
            null, null, "${Telephony.Sms.DATE} DESC"
        )
        cursor?.use {
            val idIdx = it.getColumnIndexOrThrow(Telephony.Sms._ID)
            val addrIdx = it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val bodyIdx = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
            while (it.moveToNext()) {
                val id = it.getString(idIdx)
                val addr = it.getString(addrIdx) ?: "Unknown"
                val body = (it.getString(bodyIdx) ?: "").take(60)
                smsIds.add(id)
                smsLabels.add("$addr\n$body")
            }
        }
        listView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_multiple_choice, smsLabels)
        statusText.text = "Loaded ${smsIds.size} SMS messages."
    }

    private fun deleteSelectedSms() {
        val toDelete = mutableListOf<String>()
        for (i in 0 until listView.count) {
            if (listView.isItemChecked(i)) {
                toDelete.add(smsIds[i])
            }
        }
        if (toDelete.isEmpty()) {
            Toast.makeText(this, "No messages selected", Toast.LENGTH_SHORT).show()
            return
        }
        val idsCsv = toDelete.joinToString(",")
        val deleted = contentResolver.delete(
            Telephony.Sms.CONTENT_URI,
            "${Telephony.Sms._ID} IN ($idsCsv)",
            null
        )
        Toast.makeText(this, "Deleted $deleted messages!", Toast.LENGTH_LONG).show()
        loadSmsMessages()
    }
}
