// Copyright 2000-2019 JetBrains s.r.o. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
package consulo.versionControlSystem.commit;

import consulo.versionControlSystem.history.VcsRevisionNumber;
import org.jspecify.annotations.Nullable;

import java.util.Objects;

public sealed interface CommitToAmend permits CommitToAmend.None, CommitToAmend.Resolved, CommitToAmend.Last {
    final class None implements CommitToAmend {
        public static final None INSTANCE = new None();

        private None() {
        }
    }

    sealed interface Resolved extends CommitToAmend permits Last.Known, Specific {
        VcsRevisionNumber getHash();

        String getSubject();
    }

    sealed interface Last extends CommitToAmend permits Last.Known, Last.Unknown {
        final class Known implements Resolved, Last {
            private final VcsRevisionNumber myHash;
            private final String mySubject;

            public Known(VcsRevisionNumber hash, String subject) {
                myHash = hash;
                mySubject = subject;
            }

            @Override
            public VcsRevisionNumber getHash() {
                return myHash;
            }

            @Override
            public String getSubject() {
                return mySubject;
            }

            @Override
            public boolean equals(@Nullable Object o) {
                return o instanceof Known that && myHash.equals(that.myHash) && mySubject.equals(that.mySubject);
            }

            @Override
            public int hashCode() {
                return Objects.hash(myHash, mySubject);
            }

            @Override
            public String toString() {
                return "Known(hash=" + myHash + ", subject=" + mySubject + ")";
            }
        }

        final class Unknown implements Last {
            public static final Unknown INSTANCE = new Unknown();

            private Unknown() {
            }
        }
    }

    final class Specific implements Resolved {
        private final VcsRevisionNumber myHash;
        private final String mySubject;

        public Specific(VcsRevisionNumber hash, String subject) {
            myHash = hash;
            mySubject = subject;
        }

        @Override
        public VcsRevisionNumber getHash() {
            return myHash;
        }

        @Override
        public String getSubject() {
            return mySubject;
        }

        @Override
        public boolean equals(@Nullable Object o) {
            return o instanceof Specific that && myHash.equals(that.myHash) && mySubject.equals(that.mySubject);
        }

        @Override
        public int hashCode() {
            return Objects.hash(myHash, mySubject);
        }

        @Override
        public String toString() {
            return "Specific(hash=" + myHash + ", subject=" + mySubject + ")";
        }
    }
}
