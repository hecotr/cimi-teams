package com.cimi.teams.workspace.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalFileStorageAdapterTest {
  @Test
  void storesAnImmutableArtifactSnapshotAcrossRestarts(@TempDir Path directory) {
    var first = new LocalFileStorageAdapter("http://files.local", directory.toString());
    byte[] content = {1, 2, 3};
    first.storeContent("source", content);
    var id = first.publishArtifactCopy("source", "artifact", 1);
    first.storeContent("source", new byte[] {4, 5});
    var restarted = new LocalFileStorageAdapter("http://files.local", directory.toString());
    assertThat(restarted.loadContent(id).orElseThrow()).containsExactly(1, 2, 3);
    assertThat(restarted.loadContent("source").orElseThrow()).containsExactly(4, 5);
    assertThat(restarted.loadContent("missing")).isEmpty();
  }
}
