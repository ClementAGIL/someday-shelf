package com.clementagil.somedayshelf.reader.readium

import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.FragmentFactory
import androidx.fragment.app.FragmentManager
import com.clementagil.somedayshelf.R
import org.readium.r2.navigator.epub.EpubNavigatorFragment

/**
 * Activity-level factory: when the FragmentManager restores a Readium navigator after an activity
 * recreation it cannot rebuild it (it needs the opened Publication), so it gets a dummy. The dummy
 * throws if resumed: [removeRestoredNavigator] must drop it before onResume, and
 * [ReadiumNavigatorHost] then adds a real navigator.
 */
class NavigatorRestorationFactory : FragmentFactory() {
    private val epubDummy = EpubNavigatorFragment.createDummyFactory()

    override fun instantiate(classLoader: ClassLoader, className: String): Fragment = when (className) {
        EpubNavigatorFragment::class.java.name -> epubDummy.instantiate(classLoader, className)
        else -> super.instantiate(classLoader, className)
    }
}

/**
 * Hosts a Readium navigator Fragment in Compose. The fragment is created from [fragmentFactory]
 * (which carries the publication and initial locator) and removed when this leaves composition.
 */
@Composable
fun <T : Fragment> ReadiumNavigatorHost(
    fragmentFactory: FragmentFactory,
    fragmentClass: Class<T>,
    onFragmentReady: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activity = LocalActivity.current as FragmentActivity
    val currentOnReady = rememberUpdatedState(onFragmentReady)

    AndroidView(
        factory = { context -> FragmentContainerView(context).apply { id = R.id.reader_navigator_container } },
        modifier = modifier,
    )
    DisposableEffect(fragmentFactory) {
        val fragmentManager = activity.supportFragmentManager
        val fragment: T = requireNotNull(fragmentClass.cast(fragmentFactory.instantiate(activity.classLoader, fragmentClass.name)))
        fragmentManager.beginTransaction()
            .replace(R.id.reader_navigator_container, fragment, NAVIGATOR_TAG)
            .commitNow()
        currentOnReady.value(fragment)
        onDispose {
            val transaction = fragmentManager.beginTransaction().remove(fragment)
            if (fragmentManager.isStateSaved) transaction.commitAllowingStateLoss() else transaction.commitNow()
        }
    }
}

/** Call right after `super.onCreate` of the host activity. */
fun removeRestoredNavigator(fragmentManager: FragmentManager) {
    val restored = fragmentManager.findFragmentByTag(NAVIGATOR_TAG) ?: return
    fragmentManager.beginTransaction().remove(restored).commitNow()
}

private const val NAVIGATOR_TAG = "readium_navigator"
