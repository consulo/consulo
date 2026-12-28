/*
 * Copyright 2013-2026 consulo.io
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package consulo.language.codeStyle.impl.internal.ui;

import consulo.ui.Component;
import consulo.ui.clipboard.DataTransfer;
import consulo.ui.DragAndDropTransferHandler;
import consulo.ui.Length;
import consulo.ui.annotation.RequiredUIAccess;
import consulo.ui.layout.TileLayout;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * A list whose items are tiles, their order is changed by dragging them. The items are told apart by identity.
 *
 * @author VISTALL
 * @since 2026-12-29
 */
final class DraggableTiles<Item> {
    interface TileFactory<Item> {
        @RequiredUIAccess
        Component create(Item item, int index);
    }

    private final class DragAndDropHandler implements DragAndDropTransferHandler<Component> {
        @Override
        public @Nullable DataTransfer createTransfer(Component component) {
            return null;
        }

        @Override
        public @Nullable DataTransfer createDragTransfer(Component component, List<Component> tiles, boolean move) {
            return move && tiles.size() == 1 && myItemsByTile.containsKey(tiles.getFirst()) ? DataTransfer.of("tile") : null;
        }

        @RequiredUIAccess
        @Override
        public boolean drop(Component component, DropContext<Component> context) {
            if (context.getItems().size() != 1) {
                return false;
            }

            Item dragged = myItemsByTile.get(context.getItems().getFirst());
            Item target = myItemsByTile.get(context.getTarget());
            if (dragged == null || target == null || dragged == target) {
                return false;
            }

            if (!context.isCheckOnly()) {
                myItems.remove(indexOf(dragged));
                int index = indexOf(target);
                myItems.add(context.getPosition() == DropPosition.ABOVE ? index : index + 1, dragged);
                update();
            }
            return true;
        }
    }

    private final TileFactory<Item> myTileFactory;
    private final List<Item> myItems = new ArrayList<>();
    private final Map<Component, Item> myItemsByTile = new IdentityHashMap<>();
    private final TileLayout myLayout;

    @RequiredUIAccess
    DraggableTiles(Length minTileWidth, TileFactory<Item> tileFactory) {
        myTileFactory = tileFactory;
        myLayout = TileLayout.create(minTileWidth);
        myLayout.setTransferHandler(new DragAndDropHandler());
    }

    Component getComponent() {
        return myLayout;
    }

    List<Item> getItems() {
        return List.copyOf(myItems);
    }

    @RequiredUIAccess
    void setItems(List<Item> items) {
        myItems.clear();
        myItems.addAll(items);
        update();
    }

    @RequiredUIAccess
    void add(Item item) {
        myItems.add(item);
        update();
    }

    @RequiredUIAccess
    void remove(Item item) {
        int index = indexOf(item);
        if (index >= 0) {
            myItems.remove(index);
            update();
        }
    }

    private int indexOf(Item item) {
        for (int i = 0; i < myItems.size(); i++) {
            if (myItems.get(i) == item) {
                return i;
            }
        }
        return -1;
    }

    /**
     * What a tile shows can depend on the ones before it, so all of them are made again.
     */
    @RequiredUIAccess
    void update() {
        myLayout.removeAll();
        myItemsByTile.clear();
        for (int i = 0; i < myItems.size(); i++) {
            Item item = myItems.get(i);
            Component tile = myTileFactory.create(item, i);
            myItemsByTile.put(tile, item);
            myLayout.add(tile);
        }
    }
}
