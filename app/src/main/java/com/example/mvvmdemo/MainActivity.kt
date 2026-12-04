package com.example.mvvmdemo

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider

class MainActivity : AppCompatActivity() {
    private lateinit var model: MainViewModel
    private lateinit var header: View
    private fun <T : View> field(id: Int): T = header.findViewById(id)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        model = ViewModelProvider(this)[MainViewModel::class.java]
        val list = findViewById<ListView>(R.id.history)
        ViewCompat.setOnApplyWindowInsetsListener(list) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        header = layoutInflater.inflate(R.layout.quote_header, list, false)
        list.addHeaderView(header, null, false)
        val rows = ArrayAdapter<String>(this, android.R.layout.simple_list_item_1)
        list.adapter = rows
        configureSpinner(R.id.coin, CoinCapApi.coins, model.coin) {
            model.select(it, model.fiat)
            renderPrice()
        }
        configureSpinner(R.id.fiat, CoinCapApi.currencies.keys.toList(), model.fiat) {
            model.select(model.coin, it)
            renderPrice()
        }
        val automatic = field<CheckBox>(R.id.automatic)
        automatic.isChecked = model.automatic
        automatic.setOnCheckedChangeListener { _, checked ->
            model.timerSettings(checked, model.interval)
            if (checked && !model.hasKey) enterKey()
        }
        val intervals = listOf(10, 30, 60, 300)
        configureSpinner(R.id.interval, intervals.map { "$it с" }, "${model.interval} с") {
            val seconds = it.substringBefore(' ').toInt()
            if (model.interval != seconds) model.timerSettings(model.automatic, seconds)
        }
        field<Button>(R.id.access).setOnClickListener { enterKey() }
        field<Button>(R.id.refresh).setOnClickListener {
            if (model.hasKey) model.refresh() else enterKey()
        }
        model.history.observe(this) { quotes ->
            rows.clear()
            rows.addAll(quotes.map { it.row() })
            field<TextView>(R.id.empty).visibility = if (quotes.isEmpty()) View.VISIBLE else View.GONE
            renderPrice()
        }
        model.loading.observe(this) { field<Button>(R.id.refresh).isEnabled = !it }
        model.status.observe(this) {
            field<TextView>(R.id.status).text = it.ifBlank {
                if (model.hasKey) "" else "Введи ключ CoinCap для загрузки курса."
            }
        }
    }

    private fun renderPrice() {
        val quote = model.history.value.orEmpty().firstOrNull { it.coin == model.coin && it.fiat == model.fiat }
        field<TextView>(R.id.current).text = "1 ${model.coin} = " + (quote?.amount() ?: "— ${model.fiat}")
    }

    private fun configureSpinner(id: Int, options: List<String>, current: String, changed: (String) -> Unit) {
        field<Spinner>(id).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_item, options).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            setSelection(options.indexOf(current).coerceAtLeast(0))
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>, view: View?, pos: Int, row: Long) = changed(options[pos])
                override fun onNothingSelected(parent: AdapterView<*>) = Unit
            }
        }
    }

    private fun enterKey() {
        val input = EditText(this).apply {
            hint = "API-ключ"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine()
        }
        val dialog = AlertDialog.Builder(this).setTitle("Ключ CoinCap")
            .setMessage("Вставь ключ из pro.coincap.io/dashboard. Он хранится в памяти до завершения приложения.")
            .setView(input).setNegativeButton("Отмена", null).setPositiveButton("Применить", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val value = input.text.toString().trim()
                if (value.isBlank()) input.error = "Введи ключ"
                else {
                    model.credentials(value)
                    model.refresh()
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    override fun onStart() { super.onStart(); model.visibility(true) }
    override fun onStop() { model.visibility(false); super.onStop() }
}
