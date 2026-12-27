/*
 * Copyright 2000-2014 JetBrains s.r.o.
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
package consulo.language.editor.impl.internal.rawHighlight;

import consulo.colorScheme.TextAttributes;
import consulo.colorScheme.TextAttributesKey;
import consulo.colorScheme.internal.TextAttributesState;
import consulo.component.messagebus.MessageBus;
import consulo.language.editor.annotation.HighlightSeverity;
import consulo.language.editor.impl.internal.inspection.state.SeveritiesState;
import consulo.language.editor.impl.internal.inspection.state.SeverityState;
import consulo.language.editor.rawHighlight.*;
import consulo.project.Project;
import consulo.ui.color.ColorValue;
import consulo.ui.image.Image;
import consulo.util.collection.ContainerUtil;
import consulo.util.collection.primitive.objects.ObjectIntMap;
import consulo.util.collection.primitive.objects.ObjectMaps;
import org.jspecify.annotations.Nullable;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * @author anna
 * @since 2006-02-24
 */
public class SeverityRegistrarImpl implements SeverityRegistrar {
    private final Map<String, SeverityBasedTextAttributes> myMap = new ConcurrentHashMap<>();
    private final Map<String, ColorValue> myRendererColors = new ConcurrentHashMap<>();
    
    private final MessageBus myMessageBus;

    private volatile ObjectIntMap<HighlightSeverity> myOrderMap;
    private volatile @Nullable List<String> myReadOrder;
    private @Nullable List<SeverityState> myReadSeverities;

    private static final Map<String, HighlightInfoType> STANDARD_SEVERITIES = new ConcurrentHashMap<>();

    public SeverityRegistrarImpl(MessageBus messageBus) {
        myMessageBus = messageBus;
    }

    static {
        registerStandard(HighlightInfoType.ERROR, HighlightSeverity.ERROR);
        registerStandard(HighlightInfoType.WARNING, HighlightSeverity.WARNING);
        registerStandard(HighlightInfoType.INFO, HighlightSeverity.INFO);
        registerStandard(HighlightInfoType.WEAK_WARNING, HighlightSeverity.WEAK_WARNING);
        registerStandard(HighlightInfoType.GENERIC_WARNINGS_OR_ERRORS_FROM_SERVER, HighlightSeverity.GENERIC_SERVER_ERROR_OR_WARNING);
    }

    public static void registerStandard(HighlightInfoType highlightInfoType, HighlightSeverity highlightSeverity) {
        STANDARD_SEVERITIES.put(highlightSeverity.getName(), highlightInfoType);
    }

    public static SeverityRegistrar getSeverityRegistrar(@Nullable Project project) {
        return SeverityRegistrar.getSeverityRegistrar(project);
    }

    public void registerSeverity(SeverityBasedTextAttributes info, @Nullable ColorValue renderColor) {
        HighlightSeverity severity = info.getType().getSeverity(null);
        myMap.put(severity.getName(), info);
        if (renderColor != null) {
            myRendererColors.put(severity.getName(), renderColor);
        }
        myOrderMap = null;
        HighlightDisplayLevel.registerSeverity(severity, getHighlightInfoTypeBySeverity(severity).getAttributesKey(), null);
        severitiesChanged();
    }

    private void severitiesChanged() {
        myMessageBus.syncPublisher(SeverityRegistrarChangeListener.class).severitiesChanged();
    }

    public SeverityBasedTextAttributes unregisterSeverity(HighlightSeverity severity) {
        return myMap.remove(severity.getName());
    }

    @Override
    public HighlightInfoTypeImpl getHighlightInfoTypeBySeverity(HighlightSeverity severity) {
        HighlightInfoType infoType = STANDARD_SEVERITIES.get(severity.getName());
        if (infoType != null) {
            return (HighlightInfoTypeImpl)infoType;
        }

        if (severity == HighlightSeverity.INFORMATION) {
            return (HighlightInfoTypeImpl)HighlightInfoType.INFORMATION;
        }

        SeverityBasedTextAttributes type = getAttributesBySeverity(severity);
        return (HighlightInfoTypeImpl)(type == null ? HighlightInfoType.WARNING : type.getType());
    }

    private SeverityBasedTextAttributes getAttributesBySeverity(HighlightSeverity severity) {
        return myMap.get(severity.getName());
    }

    @Override
    public @Nullable TextAttributes getTextAttributesBySeverity(HighlightSeverity severity) {
        SeverityBasedTextAttributes infoType = getAttributesBySeverity(severity);
        if (infoType != null) {
            return infoType.getAttributes();
        }
        return null;
    }

    public void readState(SeveritiesState state) {
        myMap.clear();
        myRendererColors.clear();
        if (state.severities != null) {
            for (SeverityState severity : state.severities) {
                if (severity.name == null || severity.value == null) {
                    continue;
                }
                registerSeverity(new SeverityBasedTextAttributes(severity), TextAttributesState.toColor(severity.color));
            }
        }
        myReadSeverities = state.severities;
        myReadOrder = state.severityOrder;
        myOrderMap = createOrder();
        severitiesChanged();
    }

    /**
     * @return the order which was read, with the severities it does not have at their default place
     */
    private ObjectIntMap<HighlightSeverity> createOrder() {
        List<HighlightSeverity> knownSeverities = getDefaultOrder();
        List<String> readOrder = myReadOrder;
        if (readOrder == null) {
            return fromList(knownSeverities);
        }

        List<HighlightSeverity> order = new ArrayList<>();
        for (String name : readOrder) {
            HighlightSeverity severity = getSeverity(name);
            if (severity != null && knownSeverities.contains(severity) && !order.contains(severity)) {
                order.add(severity);
            }
        }
        if (order.isEmpty()) {
            return fromList(knownSeverities);
        }

        for (int i = 0; i < knownSeverities.size(); i++) {
            HighlightSeverity severity = knownSeverities.get(i);
            if (!order.contains(severity)) {
                order.add(findIndex(order, knownSeverities, i), severity);
            }
        }
        return fromList(order);
    }

    /**
     * @return the index of the first standard severity which comes after the known one, or the end
     */
    private static int findIndex(List<HighlightSeverity> order, List<HighlightSeverity> knownSeverities, int knownIndex) {
        for (int i = 0; i < order.size(); i++) {
            HighlightInfoType type = STANDARD_SEVERITIES.get(order.get(i).getName());
            if (type != null && knownSeverities.indexOf(type.getSeverity(null)) > knownIndex) {
                return i;
            }
        }
        return order.size();
    }

    /**
     * @param state gets the severities
     */
    public void writeState(SeveritiesState state) {
        List<HighlightSeverity> order = getOrderAsList(getOrderMap());
        List<SeverityState> severities = new ArrayList<>();
        for (HighlightSeverity severity : order) {
            SeverityBasedTextAttributes attributes = getAttributesBySeverity(severity);
            if (attributes != null) {
                severities.add(attributes.writeState(myRendererColors.get(severity.getName())));
            }
        }
        List<SeverityState> readSeverities = myReadSeverities;
        // the order of the list means nothing
        boolean unchanged = readSeverities != null
            && readSeverities.size() == severities.size()
            && new HashSet<>(readSeverities).equals(new HashSet<>(severities));
        if (unchanged) {
            state.severities = readSeverities;
        }
        else {
            state.severities = severities.isEmpty() ? null : severities;
        }

        List<String> readOrder = myReadOrder;
        if (readOrder != null) {
            // may have severities of a plugin which is not installed
            state.severityOrder = readOrder;
        }
        else {
            state.severityOrder = getDefaultOrder().equals(order) ? null : ContainerUtil.map(order, HighlightSeverity::getName);
        }
    }

    private static List<HighlightSeverity> getOrderAsList(ObjectIntMap<HighlightSeverity> orderMap) {
        List<HighlightSeverity> list = new ArrayList<>();
        for (HighlightSeverity o : orderMap.keySet()) {
            list.add(o);
        }
        Collections.sort(list, (o1, o2) -> compare(o1, o2, orderMap));
        return list;
    }

    @Override
    public int getSeveritiesCount() {
        return createCurrentSeverityNames().size();
    }

    @Override
    public @Nullable HighlightSeverity getSeverityByIndex(int i) {
        for (ObjectIntMap.Entry<HighlightSeverity> entry : getOrderMap().entrySet()) {
            if (entry.getValue() == i) {
                return entry.getKey();
            }
        }
        return null;
    }

    public int getSeverityMaxIndex() {
        int[] values = getOrderMap().values().toArray();
        int max = values[0];
        for (int i = 1; i < values.length; ++i) {
            if (values[i] > max) {
                max = values[i];
            }
        }

        return max;
    }

    public @Nullable HighlightSeverity getSeverity(String name) {
        HighlightInfoType type = STANDARD_SEVERITIES.get(name);
        if (type != null) {
            return type.getSeverity(null);
        }
        SeverityBasedTextAttributes attributes = myMap.get(name);
        if (attributes != null) {
            return attributes.getSeverity();
        }
        return null;
    }

    private List<String> createCurrentSeverityNames() {
        List<String> list = new ArrayList<>();
        list.addAll(STANDARD_SEVERITIES.keySet());
        list.addAll(myMap.keySet());
        ContainerUtil.sort(list);
        return list;
    }

    public @Nullable Image getRendererIconByIndex(int i) {
        HighlightSeverity severity = getSeverityByIndex(i);
        HighlightDisplayLevel level = HighlightDisplayLevel.find(severity);
        if (level != null) {
            return level.getIcon();
        }

        return HighlightDisplayLevel.createIconByMask(myRendererColors.get(severity.getName()));
    }

    @Override
    public boolean isSeverityValid(String severityName) {
        return createCurrentSeverityNames().contains(severityName);
    }

    @Override
    public int compare(HighlightSeverity s1, HighlightSeverity s2) {
        return compare(s1, s2, getOrderMap());
    }

    private static int compare(HighlightSeverity s1, HighlightSeverity s2, ObjectIntMap<HighlightSeverity> orderMap) {
        int o1 = orderMap.getIntOrDefault(s1, -1);
        int o2 = orderMap.getIntOrDefault(s2, -1);
        return o1 - o2;
    }

    private ObjectIntMap<HighlightSeverity> getOrderMap() {
        ObjectIntMap<HighlightSeverity> orderMap;
        ObjectIntMap<HighlightSeverity> defaultOrder = null;
        while ((orderMap = myOrderMap) == null) {
            if (defaultOrder == null) {
                defaultOrder = createOrder();
            }
            boolean replaced = ORDER_MAP_UPDATER.compareAndSet(this, null, defaultOrder);
            if (replaced) {
                orderMap = defaultOrder;
                break;
            }
        }
        return orderMap;
    }

    private static final VarHandle ORDER_MAP_UPDATER;

    static {
        try {
            ORDER_MAP_UPDATER = MethodHandles.lookup().findVarHandle(SeverityRegistrarImpl.class, "myOrderMap", ObjectIntMap.class);
        }
        catch (Throwable e) {
            throw new Error(e);
        }
    }

    private static ObjectIntMap<HighlightSeverity> fromList(List<HighlightSeverity> orderList) {
        ObjectIntMap<HighlightSeverity> map = ObjectMaps.newObjectIntHashMap(orderList.size());
        for (int i = 0; i < orderList.size(); i++) {
            HighlightSeverity severity = orderList.get(i);
            map.putInt(severity, i);
        }
        return ObjectMaps.unmodified(map);
    }

    private List<HighlightSeverity> getDefaultOrder() {
        Collection<SeverityBasedTextAttributes> values = myMap.values();
        List<HighlightSeverity> order = new ArrayList<>(STANDARD_SEVERITIES.size() + values.size());
        for (HighlightInfoType type : STANDARD_SEVERITIES.values()) {
            order.add(type.getSeverity(null));
        }
        for (SeverityBasedTextAttributes attributes : values) {
            order.add(attributes.getSeverity());
        }
        ContainerUtil.sort(order);
        return order;
    }

    public void setOrder(List<HighlightSeverity> orderList) {
        myOrderMap = fromList(orderList);
        myReadOrder = null;
        severitiesChanged();
    }

    public int getSeverityIdx(HighlightSeverity severity) {
        return getOrderMap().getIntOrDefault(severity, -1);
    }

    public boolean isDefaultSeverity(HighlightSeverity severity) {
        return STANDARD_SEVERITIES.containsKey(severity.myName);
    }

    public static boolean isGotoBySeverityEnabled(HighlightSeverity minSeverity) {
        for (SeveritiesProvider provider : SeveritiesProvider.EP_NAME.getExtensionList()) {
            if (provider.isGotoBySeverityEnabled(minSeverity)) {
                return true;
            }
        }
        return minSeverity != HighlightSeverity.INFORMATION;
    }

    public static class SeverityBasedTextAttributes {
        private final TextAttributes myAttributes;
        private final HighlightInfoTypeImpl myType;

        private SeverityBasedTextAttributes(SeverityState state) {
            this(
                state.attributes == null ? new TextAttributes() : state.attributes.toAttributes(),
                new HighlightInfoTypeImpl(
                    new HighlightSeverity(Objects.requireNonNull(state.name), Objects.requireNonNull(state.value)),
                    TextAttributesKey.find(state.key == null ? state.name : state.key)
                )
            );
        }

        public SeverityBasedTextAttributes(TextAttributes attributes, HighlightInfoTypeImpl type) {
            myAttributes = attributes;
            myType = type;
        }

        public TextAttributes getAttributes() {
            return myAttributes;
        }

        public HighlightInfoTypeImpl getType() {
            return myType;
        }

        private SeverityState writeState(@Nullable ColorValue color) {
            SeverityState state = new SeverityState();
            HighlightSeverity severity = getSeverity();
            state.name = severity.getName();
            state.value = severity.myVal;
            String key = myType.getAttributesKey().getExternalName();
            state.key = key.equals(state.name) ? null : key;
            state.color = TextAttributesState.toText(color);
            state.attributes = TextAttributesState.of(myAttributes);
            return state;
        }

        public HighlightSeverity getSeverity() {
            return myType.getSeverity(null);
        }

        @Override
        public boolean equals(@Nullable Object o) {
            if (o == this) {
                return true;
            }
            return o instanceof SeverityBasedTextAttributes that
                && myAttributes.equals(that.myAttributes)
                && myType.equals(that.myType);
        }

        @Override
        public int hashCode() {
            return 31 * myAttributes.hashCode() + myType.hashCode();
        }
    }

    public Collection<SeverityBasedTextAttributes> allRegisteredAttributes() {
        return new ArrayList<>(myMap.values());
    }

    public Collection<HighlightInfoType> standardSeverities() {
        return STANDARD_SEVERITIES.values();
    }
}
