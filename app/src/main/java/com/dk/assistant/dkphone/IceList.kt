package com.dk.assistant.dkphone

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ListView

/** सरल सूची (ListView) - हर पंक्ति कोड से बनती है */
class IceList<T>(c: Context, private val make: (T) -> View) : ListView(c) {
    var items: List<T> = emptyList()
        set(v) { field = v; adapter.notifyDataSetChanged() }
    private val adapter = object : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(p: Int) = items[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, convertView: View?, parent: ViewGroup?): View = make(items[p])
    }
    init {
        setAdapter(adapter); divider = null; dividerHeight = 0; selector = android.graphics.drawable.ColorDrawable(0)
        clipToPadding = false; isVerticalScrollBarEnabled = false
    }
}
