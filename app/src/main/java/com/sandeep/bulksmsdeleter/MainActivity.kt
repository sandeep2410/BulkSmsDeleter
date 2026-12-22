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
    val dateMillis: Long,
    val category: String
)

class MainActivity : AppCompatActivity() {

    private lateinit var statusLabel: TextView
    private lateinit var btnRole: Button
    private lateinit var searchBox: EditText
    private lateinit var listView: ListView
    private lateinit var selectedCountText: TextView
    private lateinit var btnDelete: Button
    private lateinit var chipsContainer: LinearLayout

    private val allSms = mutableListOf<SmsItem>()
    private val displayedSms = mutableListOf<SmsItem>()
    private val selectedIds = mutableSetOf<String>()
    private var activeCategory = "ALL"

    private val dateFmt = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
    private val REQ_PERMISSIONS = 2001
    private val REQ_ROLE_SMS = 1001

    private val categories = listOf("ALL", "OTP", "BANK", "PROMO", "PERSONAL")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Retro Sony Ericsson dark-slate backdrop
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.parseColor("#E2E8F0"))
        }

        val mainCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // 1. Classic Ericsson-Style Header Bar
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#0F172A"), Color.parseColor("#1E293B"))
            )
            setPadding(40, 44, 40, 28)
            elevation = 8f
        }
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(this).apply {
            text = "SMS COMMANDER"
            textSize = 20f
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            letterSpacing = 0.08f
            setTextColor(Color.parseColor("#38BDF8"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val badge = TextView(this).apply {
            text = "RETRO UI"
            textSize = 10f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#0F172A"))
            background = roundedBg(Color.parseColor("#38BDF8"), 12f)
            setPadding(16, 6, 16, 6)
        }
        titleRow.addView(title)
        titleRow.addView(badge)

        statusLabel = TextView(this).apply {
            text = "Checking permissions..."
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, 10, 0, 0)
        }
        header.addView(titleRow)
        header.addView(statusLabel)
        mainCol.addView(header)

        // 2. Role / Permission Action Strip (shown only when needed)
        val roleStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(32, 16, 32, 12)
        }
        btnRole = Button(this).apply {
            text = "GRANT SMS ACCESS"
            isAllCaps = false
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
            background = roundedBg(Color.parseColor("#0284C7"), 20f)
            setPadding(32, 14, 32, 14)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setOnClickListener { ensurePermissionsAndRole() }
        }
        roleStrip.addView(btnRole)
        mainCol.addView(roleStrip)

        // 3. Floating Search Bar
        searchBox = EditText(this).apply {
            hint = "Filter sender or keyword (e.g. HDFC, OTP)..."
            textSize = 13f
            setTextColor(Color.parseColor("#0F172A"))
            setHintTextColor(Color.parseColor("#64748B"))
            setPadding(36, 22, 36, 22)
            background = roundedStrokeBg(Color.WHITE, Color.parseColor("#CBD5E1"), 28f, 2)
            elevation = 6f
            layoutParams = marginParams(28, 4, 28, 14)
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    applyFilters()
                }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        mainCol.addView(searchBox)

        // 4. Category Tabs (Horizontal Pills)
        val chipScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = marginParams(24, 0, 24, 10)
        }
        chipsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(4, 4, 4, 8)
        }
        chipScroll.addView(chipsContainer)
        mainCol.addView(chipScroll)
        renderCategoryChips()

        // 5. Floating SMS Cards List
        listView = ListView(this).apply {
            divider = null
            dividerHeight = 0
            clipToPadding = false
            setPadding(24, 8, 24, 220) // bottom space for floating dock
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        mainCol.addView(listView)
        root.addView(mainCol)

        // 6. Floating Bottom Action Dock (Ericsson-style pill)
        val floatingDock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(28, 20, 28, 20)
            background = roundedStrokeBg(Color.parseColor("#0F172A"), Color.parseColor("#334155"), 48f, 2)
            elevation = 18f
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM
            ).apply { setMargins(28, 0, 28, 36) }
        }

        selectedCountText = TextView(this).apply {
            text = "0 SEL"
            textSize = 13f
            typeface = Typeface.MONOSPACE
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.parseColor("#38BDF8"))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val btnAll = Button(this).apply {
            text = "ALL"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
            background = roundedBg(Color.parseColor("#334155"), 28f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 96
            ).apply { setMargins(0, 0, 12, 0) }
            setOnClickListener { toggleSelectAll() }
        }

        val btnLoad = Button(this).apply {
            text = "SYNC"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#0F172A"))
            background = roundedBg(Color.parseColor("#38BDF8"), 28f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 96
            ).apply { setMargins(0, 0, 12, 0) }
            setOnClickListener { loadSmsMessages() }
        }

        btnDelete = Button(this).apply {
            text = "DEL"
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.WHITE)
            background = roundedBg(Color.parseColor("#EF4444"), 28f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 96
            )
            setOnClickListener { confirmDelete() }
        }

        floatingDock.addView(selectedCountText)
        floatingDock.addView(btnAll)
        floatingDock.addView(btnLoad)
        floatingDock.addView(btnDelete)
        root.addView(floatingDock)

        setContentView(root)
        ensurePermissionsAndRole()
    }

    override fun onResume() {
        super.onResume()
        updateRoleStatus()
    }

    private fun renderCategoryChips() {
        chipsContainer.removeAllViews()
        categories.forEach { cat ->
            val isActive = cat == activeCategory
            val count = if (cat == "ALL") allSms.size else allSms.count { it.category == cat }
            val chip = Button(this).apply {
                text = if (allSms.isEmpty()) cat else "$cat ($count)"
                isAllCaps = false
                textSize = 11f
                typeface = Typeface.MONOSPACE
                setPadding(28, 12, 28, 12)
                setTextColor(if (isActive) Color.WHITE else Color.parseColor("#0F172A"))
                background = if (isActive) {
                    roundedBg(Color.parseColor("#0F172A"), 36f)
                } else {
                    roundedStrokeBg(Color.WHITE, Color.parseColor("#CBD5E1"), 36f, 2)
                }
                elevation = if (isActive) 8f else 2f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 14, 0) }
                setOnClickListener {
                    activeCategory = cat
                    renderCategoryChips()
                    applyFilters()
                }
            }
            chipsContainer.addView(chip)
        }
    }

    private fun categorizeSms(address: String, body: String): String {
        val text = body.lowercase(Locale.getDefault())
        val addr = address.lowercase(Locale.getDefault())
        return when {
            text.contains("otp") || text.contains("verification code") ||
                text.contains("one time password") || text.contains("login code") -> "OTP"
            text.contains("debited") || text.contains("credited") || text.contains("upi") ||
                text.contains("a/c") || text.contains("avl bal") || text.contains("bank") ||
                text.contains("transaction") -> "BANK"
            text.contains("offer") || text.contains("sale") || text.contains("discount") ||
                text.contains("coupon") || text.contains("cashback") || text.contains("% off") ||
                text.contains("limited time") -> "PROMO"
            addr.matches(Regex("^\\+?\\d{10,13}$")) -> "PERSONAL"
            else -> "PROMO"
        }
    }

    private fun categoryColor(cat: String): Int = when (cat) {
        "OTP" -> Color.parseColor("#F59E0B")
        "BANK" -> Color.parseColor("#10B981")
        "PROMO" -> Color.parseColor("#8B5CF6")
        "PERSONAL" -> Color.parseColor("#0EA5E9")
        else -> Color.parseColor("#64748B")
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
                Toast.makeText(this, "SMS permission required to load messages", Toast.LENGTH_LONG).show()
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
                statusLabel.text = "STATUS: READY [DEFAULT SMS ACTIVE]"
                statusLabel.setTextColor(Color.parseColor("#4ADE80"))
                btnRole.visibility = View.GONE
            }
            !permsOk -> {
                statusLabel.text = "STATUS: NEED SMS PERMISSION"
                statusLabel.setTextColor(Color.parseColor("#FBBF24"))
                btnRole.text = "ALLOW SMS PERMISSION"
                btnRole.visibility = View.VISIBLE
            }
            else -> {
                statusLabel.text = "STATUS: SET DEFAULT TO DELETE"
                statusLabel.setTextColor(Color.parseColor("#F87171"))
                btnRole.text = "SET AS DEFAULT SMS APP"
                btnRole.visibility = View.VISIBLE
            }
        }
    }

    private fun requestDefaultSmsRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_SMS) && !rm.isRoleHeld(RoleManager.ROLE_SMS)) {
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_SMS), REQ_ROLE_SMS)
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
                    val addr = it.getString(addrIdx) ?: "Unknown"
                    val body = it.getString(bodyIdx) ?: ""
                    allSms.add(
                        SmsItem(
                            id = it.getString(idIdx),
                            address = addr,
                            body = body,
                            dateMillis = it.getLong(dateIdx),
                            category = categorizeSms(addr, body)
                        )
                    )
                }
            }
        } catch (e: SecurityException) {
            Toast.makeText(this, "Allow SMS permission first", Toast.LENGTH_SHORT).show()
        }
        renderCategoryChips()
        applyFilters()
    }

    private fun applyFilters() {
        val query = searchBox.text.toString().trim().lowercase(Locale.getDefault())
        displayedSms.clear()
        for (item in allSms) {
            val matchesCat = activeCategory == "ALL" || item.category == activeCategory
            val matchesQuery = query.isEmpty() ||
                item.address.lowercase(Locale.getDefault()).contains(query) ||
                item.body.lowercase(Locale.getDefault()).contains(query)
            if (matchesCat && matchesQuery) displayedSms.add(item)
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
        selectedCountText.text = "$count/${displayedSms.size} SEL"
        btnDelete.alpha = if (count > 0) 1f else 0.45f
    }

    private fun confirmDelete() {
        if (!isDefaultSmsApp()) {
            requestDefaultSmsRole()
            Toast.makeText(this, "Set as Default SMS app first", Toast.LENGTH_LONG).show()
            return
        }
        if (selectedIds.isEmpty()) {
            Toast.makeText(this, "Select at least 1 message", Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Delete ${selectedIds.size} SMS?")
            .setMessage("This permanently removes the selected messages.")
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
            Toast.makeText(this, "Error deleting messages", Toast.LENGTH_LONG).show()
        }
    }

    private fun roundedBg(color: Int, radius: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
    }

    private fun roundedStrokeBg(color: Int, strokeColor: Int, radius: Float, strokeWidth: Int) =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radius
            setStroke(strokeWidth, strokeColor)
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
            val isSelected = selectedIds.contains(item.id)

            // Outer wrapper for floating card margin
            val wrapper = FrameLayout(this@MainActivity).apply {
                setPadding(6, 10, 6, 10)
            }

            val card = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(24, 22, 24, 22)
                elevation = if (isSelected) 12f else 5f
                background = if (isSelected) {
                    roundedStrokeBg(Color.parseColor("#E0F2FE"), Color.parseColor("#0284C7"), 28f, 3)
                } else {
                    roundedStrokeBg(Color.WHITE, Color.parseColor("#CBD5E1"), 28f, 1)
                }
            }

            val cb = CheckBox(this@MainActivity).apply {
                isChecked = isSelected
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selectedIds.add(item.id) else selectedIds.remove(item.id)
                    card.background = if (checked) {
                        roundedStrokeBg(Color.parseColor("#E0F2FE"), Color.parseColor("#0284C7"), 28f, 3)
                    } else {
                        roundedStrokeBg(Color.WHITE, Color.parseColor("#CBD5E1"), 28f, 1)
                    }
                    card.elevation = if (checked) 12f else 5f
                    updateSelectedCount()
                }
            }

            val textCol = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { setMargins(16, 0, 8, 0) }
            }

            val topLine = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }

            val sender = TextView(this@MainActivity).apply {
                text = item.address
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#0F172A"))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }

            val catBadge = TextView(this@MainActivity).apply {
                text = item.category
                textSize = 9f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.WHITE)
                background = roundedBg(categoryColor(item.category), 12f)
                setPadding(12, 4, 12, 4)
            }

            topLine.addView(sender)
            topLine.addView(catBadge)

            val snippet = TextView(this@MainActivity).apply {
                text = item.body.replace("\n", " ").take(95)
                textSize = 12f
                setTextColor(Color.parseColor("#475569"))
                setPadding(0, 6, 0, 4)
                maxLines = 2
            }

            val date = TextView(this@MainActivity).apply {
                text = dateFmt.format(Date(item.dateMillis))
                textSize = 10f
                typeface = Typeface.MONOSPACE
                setTextColor(Color.parseColor("#94A3B8"))
            }

            textCol.addView(topLine)
            textCol.addView(snippet)
            textCol.addView(date)

            card.addView(cb)
            card.addView(textCol)
            card.setOnClickListener { cb.isChecked = !cb.isChecked }
            wrapper.addView(card)
            return wrapper
        }
    }
}
