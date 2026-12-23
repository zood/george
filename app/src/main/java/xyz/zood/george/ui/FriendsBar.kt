package xyz.zood.george.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import xyz.zood.george.App
import xyz.zood.george.R
import xyz.zood.george.database.DB
import xyz.zood.george.database.FriendRecord

// FriendsBar is the bar along the bottom of the main screen that contains an
// avatar for each friend, and a button add a friend.
@Composable
fun FriendsBar(friends: List<FriendRecord>, onFriendSelected: (FriendRecord) -> Unit, onAddFriend: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(colorResource(R.color.surface))
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(6.dp))
        for (friend in friends) {
            val user = friend.user ?: continue
            Box(
                modifier = Modifier
                    .size(52.dp, 64.dp)
                    .clickable { onFriendSelected(friend) },
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.shadow(6.dp, CircleShape)) {
                    Avatar(user.username, 40.dp, isMe = false)
                }
            }
        }
        // A rule between the friends and the add friend button
        Box(Modifier.size(13.dp, 64.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(1.dp, 40.dp)
                    .background(colorResource(R.color.divider))
            )
        }
        Box(
            modifier = Modifier
                .size(52.dp, 64.dp)
                .clickable(onClick = onAddFriend),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .shadow(6.dp, CircleShape)
                    .background(colorResource(R.color.surface_high), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_sharp_person_add_24dp),
                    contentDescription = stringResource(R.string.add_friend),
                    tint = colorResource(R.color.zood_blue),
                )
            }
        }
    }
}

// FriendsBarWithData shows the friends bar with the friends in the database. It reloads the whole
// list, a few rows, when a friend is added or removed.
@Composable
fun FriendsBarWithData(onFriendSelected: (FriendRecord) -> Unit, onAddFriend: () -> Unit) {
    val friends = remember { mutableStateOf<List<FriendRecord>>(emptyList()) }
    DisposableEffect(Unit) {
        val reload = {
            App.runInBackground {
                val list = DB.get().getFriends()
                App.runOnUiThread { friends.value = list }
            }
        }
        // DB holds weak references to its listeners, so this effect keeps the listener until
        // it's disposed.
        val listener = object : DB.Listener {
            override fun onFriendRemoved(friendId: Long) {
                reload()
            }

            override fun onLocationSharingGranted(userId: Long) {
                reload()
            }

            override fun onStartedSharingWithUser(userId: Long) {
                reload()
            }
        }
        DB.get().addListener(listener)
        reload()
        onDispose {
            DB.get().removeListener(listener)
        }
    }
    FriendsBar(friends.value, onFriendSelected, onAddFriend)
}
