package xyz.zood.george.ui

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import xyz.zood.george.R

private class Slide(@DrawableRes val image: Int, @StringRes val title: Int, @StringRes val body: Int)

private val slides = listOf(
    Slide(R.drawable.onboarding_add_friends, R.string.onboarding_title_1, R.string.onboarding_body_1),
    Slide(R.drawable.onboarding_share_location, R.string.onboarding_title_2, R.string.onboarding_body_2),
    Slide(R.drawable.onboarding_safe_secure, R.string.onboarding_title_3, R.string.onboarding_body_3),
    Slide(R.drawable.onboarding_permission, R.string.onboarding_title_4, R.string.onboarding_body_4),
)

// OnboardingScreen introduces the app to a new user in slides they can swipe through. The button
// moves to the next slide, and on the last slide it calls onDone.
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { slides.size })
    val scope = rememberCoroutineScope()
    // done is set by the first tap on Start, so a second tap can't call onDone again.
    val done = remember { mutableStateOf(false) }
    val lastPage = slides.size - 1

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    ) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            SlideContent(slides[page])
        }

        // The page dots are centered across the bottom, level with the button.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = ContentMaxWidth)
                .fillMaxWidth()
                .padding(bottom = 24.dp)
        ) {
            Row(Modifier.align(Alignment.Center)) {
                for (i in 0 until slides.size) {
                    val color: Color
                    if (i == pagerState.currentPage) {
                        color = colorResource(R.color.zood_blue)
                    } else {
                        color = colorResource(R.color.divider)
                    }
                    Box(
                        Modifier
                            .padding(8.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                }
            }
            val label: String
            if (pagerState.currentPage == lastPage) {
                label = stringResource(R.string.start)
            } else {
                label = stringResource(R.string.next)
            }
            TextButton(
                onClick = {
                    if (pagerState.currentPage == lastPage) {
                        done.value = true
                        onDone()
                    } else {
                        scope.launch {
                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                        }
                    }
                },
                enabled = !done.value,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 24.dp),
            ) {
                Text(allCaps(label))
            }
        }
    }
}

@Composable
private fun SlideContent(slide: Slide) {
    // The image starts 15% of the way down and is 75% of the width, and the title starts 8% of
    // the height below it. The page grows no wider than ContentMaxWidth, so on a wide screen the
    // image doesn't push the text off the bottom.
    BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val height = maxHeight.value
        Column(
            Modifier
                .fillMaxHeight()
                .widthIn(max = ContentMaxWidth)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height((height * 0.15f).dp))
            Image(
                painter = painterResource(slide.image),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth(0.75f)
                    .aspectRatio(1f),
            )
            Spacer(Modifier.height((height * 0.08f).dp))
            Text(
                text = stringResource(slide.title),
                style = MaterialTheme.typography.titleLarge,
                color = colorResource(R.color.text_primary),
            )
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(slide.body),
                style = MaterialTheme.typography.bodyMedium,
                color = colorResource(R.color.text_secondary),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
            )
        }
    }
}

@Preview(name = "Light")
@Preview(name = "Dark", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun OnboardingScreenPreview() {
    ZoodTheme {
        OnboardingScreen(onDone = {})
    }
}
