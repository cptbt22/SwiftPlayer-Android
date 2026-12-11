package com.swiftplayer.ui.home

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter
import com.swiftplayer.ui.home.fragments.EmbyFragment
import com.swiftplayer.ui.home.fragments.LocalMediaFragment

/**
 * 主界面分页（v2.6.0：移除局域网 SMB 页，只剩本地 / Emby 两源）。
 */
class MainPagerAdapter(activity: FragmentActivity) : FragmentStateAdapter(activity) {

    private var localFragment: LocalMediaFragment? = null
    private var embyFragment: EmbyFragment? = null

    override fun getItemCount(): Int = 2

    override fun createFragment(position: Int): Fragment {
        return when (position) {
            0 -> LocalMediaFragment().also { localFragment = it }
            1 -> EmbyFragment().also { embyFragment = it }
            else -> throw IllegalArgumentException("Invalid position: $position")
        }
    }

    fun getLocalFragment(): LocalMediaFragment? = localFragment

    fun getEmbyFragment(): EmbyFragment? = embyFragment

    fun refreshAll() {
        localFragment?.refresh()
    }
}
