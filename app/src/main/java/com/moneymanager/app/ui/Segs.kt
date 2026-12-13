package com.moneymanager.app.ui

import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import com.moneymanager.app.R
import com.moneymanager.app.sms.Sims

/** Segmented buttons (one choice of a few), used for SIM, theme and language. */
object Segs {

    fun fill(group: RadioGroup, labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
        group.setOnCheckedChangeListener(null)
        group.removeAllViews()
        val inflater = LayoutInflater.from(group.context)
        labels.forEachIndexed { i, label ->
            val b = inflater.inflate(R.layout.item_seg, group, false) as RadioButton
            b.id = View.generateViewId()
            b.text = label
            b.tag = i
            if (i == labels.lastIndex) (b.layoutParams as LinearLayout.LayoutParams).marginEnd = 0
            group.addView(b)
            if (i == selected) b.isChecked = true
        }
        group.setOnCheckedChangeListener { g, id ->
            val b = g.findViewById<RadioButton>(id) ?: return@setOnCheckedChangeListener
            if (b.isChecked) {
                Motion.bounce(b)
                onPick(b.tag as Int)
            }
        }
    }

    /**
     * SIM choice: "Phone default" plus one button per SIM card. Without the phone permission it shows
     * a single button that asks for it ([askPermission]). [onPick] gets a subscription id, or -1 for default.
     */
    fun sims(a: BaseActivity, group: RadioGroup, selectedSubId: Int, askPermission: () -> Unit, onPick: (Int) -> Unit) {
        if (!Sims.canList(a)) {
            fill(group, listOf(a.getString(R.string.sim_show)), -1) { askPermission() }
            return
        }
        val sims = Sims.list(a)
        val labels = listOf(a.getString(R.string.sim_default_short)) +
            sims.map { s -> "SIM ${s.slot}" + if (s.carrier.isNotBlank()) "\n${s.carrier}" else "" }
        val selected = sims.indexOfFirst { it.subId == selectedSubId } + 1
        fill(group, labels, selected) { i -> onPick(if (i == 0) -1 else sims[i - 1].subId) }
    }
}
