package dev.ragdoll.nm;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BlockSurfaceTest {
    @Test void adjacentDifferentSurfacesKeepTheirOwnTopFaces() {
        var mesh = BlockMesh.build(List.of(
                BlockMesh.surfaceBox(0, 0, 0, 1, 1, 1, BlockMesh.ICE),
                BlockMesh.surfaceBox(1, 0, 0, 2, 1, 1, BlockMesh.SLIME),
                BlockMesh.surfaceBox(2, 0, 0, 3, 1, 1, 0)
        ));
        byte[] materials = mesh.materialRows();
        assertEquals(mesh.tris.size(), materials.length);
        int[] topFaces = new int[3];
        for (int i = 0; i < materials.length; i++) {
            int[] tri = mesh.tris.get(i);
            if (mesh.verts.get(tri[0])[1] != 1 || mesh.verts.get(tri[1])[1] != 1 || mesh.verts.get(tri[2])[1] != 1) continue;
            double x = (mesh.verts.get(tri[0])[0] + mesh.verts.get(tri[1])[0] + mesh.verts.get(tri[2])[0]) / 3;
            int block = (int) x;
            int expected = switch (block) {
                case 0 -> BlockMesh.ICE;
                case 1 -> BlockMesh.SLIME;
                default -> 255;
            };
            assertEquals(expected, Byte.toUnsignedInt(materials[i]));
            topFaces[block]++;
        }
        for (int faces : topFaces) assertEquals(2, faces);
    }
}
