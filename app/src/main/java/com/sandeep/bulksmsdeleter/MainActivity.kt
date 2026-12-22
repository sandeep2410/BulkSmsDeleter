package com.sandeep.bulksmsdeleter

import android.Manifest
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.*

data class SmsItem(
    val id: String,
    val address: String,
    val body: String,
    val dateMillis: Long
)

class MainActivity : AppCompatActivity() {

    private lateinit var statusLabel: TextView
    private lateinit var btnRole: Button
    private lateinit var searchBox: EditText
    private lateinit var listView: ListView
    private lateinit var selectedCountText: TextView
    private lateinit var btnDelete: Button

    private val allSms = mutableListOf<SmsItem>()
    private val displayedSms = mutableListOf<SmsItem>()
    private val selectedIds = mutableSetOf<String>()
    private var activeFilter = "ALL"

    private val dateFmt = SimpleDateFormat("dd MMM", Locale.getDefault())
    private val REQ_PERMISSIONS = 2001
    private val REQ_ROLE_SMS = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F5F7FA"))
        }

        // 1. Header Bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1A73E8"))
            setPadding(40, 48, 40, 32)
        }
        val title = TextView(this).apply {
            text = "Bulk SMS Deleter"
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        val sub = TextView(this).apply {
            text = "Filter, select & clear clutter safely"
            textSize = 13f
            setTextColor(Color.parseColor("#D2E3FC"))
        }
        header.addView(title)
        header.addView(sub)
        root.addView(header)

        // 2. Role Status Card
        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(32, 24, 32, 24)
            background = roundedBg(Color.WHITE, 24f)
            layoutParams = marginParams(28, 20, 28, 12)
        }
        statusLabel = TextView(this).apply {
            text = "Checking permissions..."
            textSize = 13f
            setTextColor(Color.parseColor("#202124"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        btnRole = Button(this).apply {
            text = "Grant Access"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBg(Color.parseColor("#1A73E8"), 16f)
            setPadding(28, 12, 28, 12)
            setOnClickListener { ensurePermissionsAndRole() }
        }
        statusCard.addView(statusLabel)
        statusCard.addView(btnRole)
        root.addView(statusCard)

        // 3. Search Bar
        searchBox = EditText(this).apply {
            hint = "Search sender or keyword (e.g. OTP, HDFC)..."
            textSize = 14f
            setPadding(36, 24, 36, 24)
            background = roundedBg(Color.WHITE, 24f)
            layoutParams = marginParams(28, 8, 28, 12)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    applyFilters()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        root.addView(searchBox)

        // 4. Quick Filter Chips Row
        val chipRow = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = marginParams(28, 0, 28, 12)
        }
        val chipsInner = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val filters = listOf(
            "ALL" to "All",
            "OTP" to "OTPs",
            "OLD" to "30+ Days",
            "PROMO" to "Promos"
        )
        filters.forEach { (key, label) ->
            val chip = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 12f
                setPadding(28, 10, 28, 10)
                setTextColor(Color.parseColor("#1A73E8"))
                background = roundedBg(Color.parseColor("#E8F0FE"), 40f)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 14, 0) }
                setOnClickListener {
                    activeFilter = key
                    applyFilters()
                }
            }
            chipsInner.addView(chip)
        }
        val btnSelectAll = Button(this).apply {
            text = "Toggle All"
            isAllCaps = false
            textSize = 12f
            setPadding(28, 10, 28, 10)
            setTextColor(Color.WHITE)
            background = roundedBg(Color.parseColor("#34A853"), 40f)
            setOnClickListener { toggleSelectAll() }
        }
        chipsInner.addView(btnSelectAll)
        chipRow.addView(chipsInner)
        root.addView(chipRow)

        // 5. Message List
        listView = ListView(this).apply {
            dividerHeight = 1
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { setMargins(20, 0, 20, 0) }
        }
        root.addView(listView)

        // 6. Sticky Bottom Bar
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(36, 20, 36, 24)
            elevation = 12f
        }
        selectedCountText = TextView(this).apply {
            text = "0 selected"
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#202124"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnReload = Button(this).apply {
            text = "Load"
            isAllCaps = false
            setTextColor(Color.parseColor("#1A73E8"))
            background = roundedBg(Color.parseColor("#E8F0FE"), 18f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 16, 0) }
            setOnClickListener { loadSmsMessages() }
        }
        btnDelete = Button(this).apply {
            text = "Delete"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = roundedBg(Color.parseColor("#D93025"), 18f)
            setPadding(36, 14, 36, 14)
            setOnClickListener { confirmDelete() }
        }
        bottomBar.addView(selectedCountText)
        bottomBar.addView(btnReload)
        bottomBar.addView(btnDelete)
        root.addView(bottomBar)

        setContentView(root)
        ensurePermissionsAndRole()
    }

    override fun onResume() {
        super.onResume()
        updateRoleStatus()
    }

    private fun hasSmsPermissions(): Boolean {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
    }

    private fun isDefaultSmsApp(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_SMS) == true
        } else {
            Telephony.Sms.getDefaultSmsPackage(this) == packageName
        }
    }

    private fun ensurePermissionsAndRole() {
        if (!hasSmsPermissions()) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.READ_SMS,
                    Manifest.permission.SEND_SMS,
                    Manifest.permission.RECEIVE_SMS
                ),
                REQ_PERMISSIONS
            )
            return
        }
        if (!isDefaultSmsApp()) {
            requestDefaultSmsRole()
        } else {
            loadSmsMessages()
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMISSIONS) {
            if (hasSmsPermissions()) {
                if (!isDefaultSmsApp()) requestDefaultSmsRole() else loadSmsMessages()
            } else {
                Toast.makeText(this, "SMS permission is needed to read messages", Toast.LENGTH_LONG).show()
            }
            updateRoleStatus()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_ROLE_SMS) {
            updateRoleStatus()
            if (isDefaultSmsApp()) loadSmsMessages()
        }
    }

    private fun updateRoleStatus() {
        val permsOk = hasSmsPermissions()
        val roleOk = isDefaultSmsApp()
        when {
            permsOk && roleOk -> {
                statusLabel.text = "Ready: Permissions & Default SMS active"
                statusLabel.setTextColor(Color.parseColor("#137333"))
                btnRole.visibility = View.GONE
            }
            !permsOk -> {
                statusLabel.text = "Tap Grant Access to allow SMS permission"
                statusLabel.setTextColor(Color.parseColor("#C5221F"))
                btnRole.text = "Allow SMS"
                btnRole.visibility = View.VISIBLE
            }
            else -> {
                statusLabel.text = "Set as Default SMS app to delete"
                statusLabel.setTextColor(Color.parseColor("#C5221F"))
                btnRole.text = "Set Default"
                btnRole.visibility = View.VISIBLE
            }
        }
    }

    private fun requestDefaultSmsRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS) && !rm.isRoleHeld(RoleManager.ROLE_SMS)) {
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_SMS), REQ_ROLE_SMS)
            } else {
                Toast.makeText(this, "Open Settings -> Apps -> Default apps -> SMS app", Toast.LENGTH_LONG).show()
            }
        } else {
            val intent = Intent(Telephony.Sms.Intents.ACTION_CHANGE_DEFAULT)
            intent.putExtra(Telephony.Sms.Intents.EXTRA_PACKAGE_NAME, packageName)
            startActivity(intent)
        }
    }

    private fun loadSmsMessages() {
        if (!hasSmsPermissions()) {
            ensurePermissionsAndRole()
            return
        }
        allSms.clear()
        selectedIds.clear()
        try {
            val cursor = contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                null, null, "${Telephony.Sms.DATE} DESC"
            )
            cursor?.use {
                val idIdx = it.getColumnIndexOrThrow(Telephony.Sms._ID)
                val addrIdx = it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
                val bodyIdx = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
                val dateIdx = it.getColumnIndexOrThrow(Telephony.Sms.DATE)
                while (it.moveToNext()) {
                    allSms.add(
                        SmsItem(
                            id = it.getString(idIdx),
                            address = it.getString(addrIdx) ?: "Unknown",
                            body = it.getString(bodyIdx) ?: "",
                            dateMillis = it.getLong(dateIdx)
                        )
                    )
                }
            }
        } catch (e: SecurityException) {
            Toast.makeText(this, "Allow SMS permission and set as Default SMS app", Toast.LENGTH_SHORT).show()
        }
        applyFilters()
    }

    private fun applyFilters() {
        val query = searchBox.text.toString().trim().lowercase(Locale.getDefault())
        val thirtyDaysAgo = System.currentTimeMillis() - (30L * 24 * 60 * 60 * 1000)

        displayedSms.clear()
        for (item in allSms) {
            val matchesQuery = query.isEmpty() ||
                item.address.lowercase(Locale.getDefault()).contains(query) ||
                item.body.lowercase(Locale.getDefault()).contains(query)

            val lowerBody = item.body.lowercase(Locale.getDefault())
            val matchesChip = when (activeFilter) {
                "OTP" -> lowerBody.contains("otp") || lowerBody.contains("verification code") || lowerBody.contains("one time password")
                "OLD" -> item.dateMillis < thirtyDaysAgo
                "PROMO" -> lowerBody.contains("offer") || lowerBody.contains("sale") || lowerBody.contains("discount") || lowerBody.contains("off") || lowerBody.contains("coupon")
                else -> true
            }
            if (matchesQuery && matchesChip) displayedSms.add(item)
        }
        listView.adapter = SmsAdapter()
        updateSelectedCount()
    }

    private fun toggleSelectAll() {
        val allSelected = displayedSms.isNotEmpty() && displayedSms.all { selectedIds.contains(it.id) }
        if (allSelected) {
            displayedSms.forEach { selectedIds.remove(it.id) }
        } else {
            displayedSms.forEach { selectedIds.add(it.id) }
        }
        (listView.adapter as? BaseAdapter)?.notifyDataSetChanged()
        updateSelectedCount()
    }

    private fun updateSelectedCount() {
        val count = selectedIds.size
        selectedCountText.text = "$count selected (${displayedSms.size} shown)"
        btnDelete.alpha = if (count > 0) 1f else 0.5f
    }

    private fun confirmDelete() {
        if (!isDefaultSmsApp()) {
            requestDefaultSmsRole()
            Toast.makeText(this, "Set as Default SMS app first to delete", Toast.LENGTH_LONG).show()
            return
        }
        if (selectedIds.isEmpty()) {
            Toast.makeText(this, "No messages selected", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Delete ${selectedIds.size} SMS messages?")
            .setMessage("This permanently removes the selected messages from your phone.")
            .setPositiveButton("Delete") { _, _ -> deleteSelectedSms() }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun deleteSelectedSms() {
        val idsCsv = selectedIds.joinToString(",")
        try {
            val deleted = contentResolver.delete(
                Telephony.Sms.CONTENT_URI,
                "${Telephony.Sms._ID} IN ($idsCsv)",
                null
            )
            Toast.makeText(this, "Deleted $deleted messages", Toast.LENGTH_LONG).show()
            loadSmsMessages()
        } catch (e: Exception) {
            Toast.makeText(this, "Failed: Make sure this is the Default SMS app", Toast.LENGTH_LONG).show()
        }
    }

    private fun roundedBg(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

    private fun marginParams(l: Int, t: Int, r: Int, b: Int) =
        LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(l, t, r, b) }

    inner class SmsAdapter : BaseAdapter() {
        override fun getCount(): Int = displayedSms.size
        override fun getItem(position: Int): Any = displayedSms[position]
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val item = displayedSms[position]
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(Color.WHITE)
                setPadding(24, 22, 24, 22)
            }
            val cb = CheckBox(this@MainActivity).apply {
                isChecked = selectedIds.contains(item.id)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedIds.add(item.id) else selectedIds.remove(item.id)
                    updateSelectedCount()
                }
            }
            val textCol = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { setMargins(16, 0, 12, 0) }
            }
            val topLine = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            val sender = TextView(this@MainActivity).apply {
                text = item.address
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#202124"))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val date = TextView(this@MainActivity).apply {
                text = dateFmt.format(Date(item.dateMillis))
                textSize = 11f
                setTextColor(Color.parseColor("#5F6368"))
            }
            topLine.addView(sender)
            topLine.addView(date)

            val snippet = TextView(this@MainActivity).apply {
                text = item.body.replace("\n", " ").take(90)
                textSize = 12f
                setTextColor(Color.parseColor("#5F6368"))
                maxLines = 2
            }
            textCol.addView(topLine)
            textCol.addView(snippet)

            row.addView(cb)
            row.addView(textCol)
            row.setOnClickListener { cb.isChecked = !cb.isChecked }
            return row
        }
    }
}
