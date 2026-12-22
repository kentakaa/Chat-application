package com.arshad.chat_backend.service.ws;

import com.arshad.chat_backend.entity.ChatRoom;
import com.arshad.chat_backend.repository.RoomRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RoomSnapshotCacheTest {

    @Mock private RoomRepository roomRepository;

    private RoomSnapshotCache cache;

    @BeforeEach
    void setUp() {
        cache = new RoomSnapshotCache(roomRepository);
    }

    private ChatRoom room(String name, String status, String initiator, String... members) {
        ChatRoom room = new ChatRoom();
        room.setName(name);
        room.setRequestStatus(status);
        room.setInitiator(initiator);
        room.setMembers(new ArrayList<>(List.of(members)));
        return room;
    }

    @Test
    void getOrLoad_firstCall_loadsFromRepository() {
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "ACCEPTED", "alice", "alice", "bob")));

        Optional<RoomSnapshot> snapshot = cache.getOrLoad("r1");

        assertThat(snapshot).isPresent();
        assertThat(snapshot.get().status()).isEqualTo("ACCEPTED");
        assertThat(snapshot.get().initiator()).isEqualTo("alice");
        assertThat(snapshot.get().members()).containsExactly("alice", "bob");
        verify(roomRepository, times(1)).findByName("r1");
    }

    @Test
    void getOrLoad_secondCall_usesCache() {
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "ACCEPTED", "alice", "alice")));

        cache.getOrLoad("r1");
        cache.getOrLoad("r1");

        verify(roomRepository, times(1)).findByName("r1");
    }

    @Test
    void evict_removesCachedSnapshot_forcesReload() {
        when(roomRepository.findByName("r1"))
                .thenReturn(Optional.of(room("r1", "ACCEPTED", "alice", "alice")));

        cache.getOrLoad("r1");
        cache.evict("r1");
        cache.getOrLoad("r1");

        verify(roomRepository, times(2)).findByName("r1");
    }

    @Test
    void getOrLoad_missingRoom_returnsEmptyAndIsNotCached() {
        when(roomRepository.findByName("ghost")).thenReturn(Optional.empty());

        assertThat(cache.getOrLoad("ghost")).isEmpty();
        assertThat(cache.getOrLoad("ghost")).isEmpty();

        verify(roomRepository, times(2)).findByName("ghost");
    }

    @Test
    void getOrLoad_nullRoomId_returnsEmptyWithoutDb() {
        assertThat(cache.getOrLoad(null)).isEmpty();
        verifyNoInteractions(roomRepository);
    }

    @Test
    void evict_nullRoomId_doesNothing() {
        cache.evict(null);
        verifyNoInteractions(roomRepository);
    }
}
