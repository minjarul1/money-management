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
     * SIM choice: "Phone default", "SIM 1", "SIM 2" (one button per slot; shown without any permission,
     * carrier names appear once allowed). [onPick] gets the slot: 0 = default, 1 = SIM 1, 2 = SIM 2.
     * Picking a SIM without the phone permission calls [askPermission]; the pick is still passed on.
     */
    fun sims(a: BaseActivity, group: RadioGroup, selectedSlot: Int, askPermission: () -> Unit, onPick: (Int) -> Unit) {
        val known = Sims.list(a)
        val slots = maxOf(Sims.slotCount(a), known.maxOfOrNull { it.slot } ?: 0)
        val labels = listOf(a.getString(R.string.sim_default_short)) + (1..slots).map { slot ->
            val carrier = known.firstOrNull { it.slot == slot }?.carrier.orEmpty()
            "SIM $slot" + if (carrier.isNotBlank()) "\n$carrier" else ""
        }
        fill(group, labels, selectedSlot.coerceIn(0, slots)) { slot ->
            onPick(slot)
            if (slot > 0 && !Sims.canList(a)) askPermission()
        }
    }
}
