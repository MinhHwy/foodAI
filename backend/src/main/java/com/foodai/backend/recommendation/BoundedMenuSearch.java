package com.foodai.backend.recommendation;

import java.util.*;
import java.util.function.*;

/** Shared iteration order and attempt accounting; callers retain their pricing policy. */
public final class BoundedMenuSearch {
    private BoundedMenuSearch() {}
    public record Expansion<S>(List<S> states, int attempts, boolean exhausted) {}
    public static <S> Expansion<S> expand(List<S> beam, int size, int remaining,
                                        ToIntFunction<S> startIndex, BiFunction<S,Integer,S> extend) {
        var next=new ArrayList<S>();int attempts=0;
        for(S state:beam) for(int i=startIndex.applyAsInt(state);i<size;i++) {
            if(attempts>=remaining)return new Expansion<>(List.copyOf(next),attempts,true);
            attempts++;S result=extend.apply(state,i);if(result!=null)next.add(result);
        }
        return new Expansion<>(List.copyOf(next),attempts,false);
    }
}
