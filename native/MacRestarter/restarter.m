/*
 * Copyright 2000-2017 JetBrains s.r.o.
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

#import <AppKit/AppKit.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>
#include <errno.h>

static NSString *const kTeamRequirement = @"=anchor apple generic and certificate leaf[subject.OU] = \"CDUQV9D9ZK\"";

static NSString *const kCancelled = @"cancelled";

static int runTool(NSString *path, NSArray<NSString *> *arguments) {
    NSTask *task = [[NSTask alloc] init];
    task.launchPath = path;
    task.arguments = arguments;
    task.standardError = [NSFileHandle fileHandleWithNullDevice];
    @try {
        [task launch];
    }
    @catch (NSException *e) {
        return -1;
    }
    [task waitUntilExit];
    return task.terminationStatus;
}

static long long buildNumber(NSString *app) {
    NSString *platform = [app stringByAppendingPathComponent:@"Contents/platform"];
    long long result = -1;
    for (NSString *name in [[NSFileManager defaultManager] contentsOfDirectoryAtPath:platform error:nil]) {
        if ([name hasPrefix:@"build"]) {
            long long number = [[name substringFromIndex:5] longLongValue];
            if (number > result) {
                result = number;
            }
        }
    }
    return result;
}

static NSString *moveApp(NSString *target, NSString *copy, NSString *workDirectory, int swapError) {
    NSString *old = [workDirectory stringByAppendingPathComponent:@"old.app"];
    if (rename([target fileSystemRepresentation], [old fileSystemRepresentation]) != 0) {
        return [NSString stringWithFormat:@"Cannot replace %@: %s, %s", target, strerror(swapError), strerror(errno)];
    }

    if (rename([copy fileSystemRepresentation], [target fileSystemRepresentation]) != 0) {
        NSString *result = [NSString stringWithFormat:@"Cannot move the new version to %@: %s", target, strerror(errno)];
        rename([old fileSystemRepresentation], [target fileSystemRepresentation]);
        return result;
    }

    return nil;
}

static NSString *swapApp(NSString *target, NSString *staged) {
    NSFileManager *fileManager = [NSFileManager defaultManager];

    long long newBuild = buildNumber(staged);
    long long oldBuild = buildNumber(target);
    if (newBuild <= 0 || newBuild <= oldBuild) {
        return [NSString stringWithFormat:@"Build %lld is not newer than the installed build %lld", newBuild, oldBuild];
    }

    NSString *workDirectory = [[target stringByDeletingLastPathComponent] stringByAppendingPathComponent:@".Consulo-update"];
    NSString *copy = [workDirectory stringByAppendingPathComponent:[target lastPathComponent]];

    [fileManager removeItemAtPath:workDirectory error:nil];

    NSError *error = nil;
    if (![fileManager createDirectoryAtPath:workDirectory withIntermediateDirectories:NO attributes:nil error:&error]) {
        return [NSString stringWithFormat:@"Cannot create %@: %@", workDirectory, error.localizedDescription];
    }

    NSString *result = nil;
    if (runTool(@"/usr/bin/ditto", @[staged, copy]) != 0) {
        result = [NSString stringWithFormat:@"Cannot copy %@ to %@", staged, copy];
    }
    else if (runTool(@"/usr/bin/xattr", @[@"-dr", @"com.apple.quarantine", copy]) < 0) {
        result = [NSString stringWithFormat:@"Cannot run xattr on %@", copy];
    }
    else if (runTool(@"/usr/bin/codesign", @[@"--verify", @"--deep", @"--strict", @"-R", kTeamRequirement, copy]) != 0) {
        result = [NSString stringWithFormat:@"Signature check failed for %@", copy];
    }
    else if (renamex_np([copy fileSystemRepresentation], [target fileSystemRepresentation], RENAME_SWAP) != 0) {
        int swapError = errno;
        result = moveApp(target, copy, workDirectory, swapError);
    }

    [fileManager removeItemAtPath:workDirectory error:nil];
    return result;
}

static NSString *appleScriptString(NSString *value) {
    NSString *escaped = [value stringByReplacingOccurrencesOfString:@"\\" withString:@"\\\\"];
    escaped = [escaped stringByReplacingOccurrencesOfString:@"\"" withString:@"\\\""];
    return [NSString stringWithFormat:@"quoted form of \"%@\"", escaped];
}

static NSString *swapAppAsAdministrator(NSString *helper, NSString *target, NSString *staged) {
    NSString *prompt = [NSString stringWithFormat:@"Consulo wants to install an update into %@.", [target stringByDeletingLastPathComponent]];
    prompt = [[prompt stringByReplacingOccurrencesOfString:@"\\" withString:@"\\\\"] stringByReplacingOccurrencesOfString:@"\"" withString:@"\\\""];

    NSString *source = [NSString stringWithFormat:@"do shell script %@ & \" --swap \" & %@ & \" \" & %@ with prompt \"%@\" with administrator privileges",
                        appleScriptString(helper), appleScriptString(target), appleScriptString(staged), prompt];

    NSDictionary *errorInfo = nil;
    NSAppleScript *script = [[NSAppleScript alloc] initWithSource:source];
    if ([script executeAndReturnError:&errorInfo] != nil) {
        return nil;
    }

    if ([errorInfo[NSAppleScriptErrorNumber] intValue] == -128) {
        return kCancelled;
    }

    NSString *message = errorInfo[NSAppleScriptErrorMessage];
    return message != nil ? message : @"Administrator step failed";
}

static BOOL isWritable(NSString *path) {
    return access([path fileSystemRepresentation], W_OK) == 0;
}

static void cleanPlatformDirectory(NSString *platformDirectory) {
    NSFileManager *fileManager = [NSFileManager defaultManager];
    for (NSString *name in [fileManager contentsOfDirectoryAtPath:platformDirectory error:nil]) {
        if ([name hasPrefix:@"build"] || [name isEqualToString:@"update"]) {
            [fileManager removeItemAtPath:[platformDirectory stringByAppendingPathComponent:name] error:nil];
        }
    }
}

static void update(NSString *helper, NSString *target, NSString *staged, NSString *platformDirectory) {
    NSString *errorFile = [platformDirectory stringByAppendingPathComponent:@"update-error.txt"];
    [[NSFileManager defaultManager] removeItemAtPath:errorFile error:nil];

    NSString *error;
    if (isWritable([target stringByDeletingLastPathComponent]) && isWritable(target)) {
        error = swapApp(target, staged);
    }
    else {
        error = swapAppAsAdministrator(helper, target, staged);
    }

    if (error == nil) {
        cleanPlatformDirectory(platformDirectory);
    }
    else if (error != kCancelled) {
        [[NSFileManager defaultManager] removeItemAtPath:[platformDirectory stringByAppendingPathComponent:@"update"] error:nil];
        [error writeToFile:errorFile atomically:YES encoding:NSUTF8StringEncoding error:nil];
    }
}

static void waitForParentExit(void) {
    useconds_t interval = 500 * 1000;
    while (getppid() != 1) {
        usleep(interval);
    }
}

static void runCommand(int argc, const char *argv[], int from) {
    if (argc <= from) {
        return;
    }

    NSString *launchPath = [NSString stringWithUTF8String:argv[from]];
    NSMutableArray *arguments = [NSMutableArray array];
    for (int i = from + 1; i < argc; i++) {
        [arguments addObject:[NSString stringWithUTF8String:argv[i]]];
    }
    NSTask *task = [NSTask launchedTaskWithLaunchPath:launchPath arguments:arguments];
    [task waitUntilExit];
}

int main(int argc, const char *argv[]) {
    @autoreleasepool {
        if (argc < 2) return EXIT_FAILURE;

        if (strcmp(argv[1], "--swap") == 0) {
            if (argc < 4) return EXIT_FAILURE;

            NSString *error = swapApp([NSString stringWithUTF8String:argv[2]], [NSString stringWithUTF8String:argv[3]]);
            if (error != nil) {
                fprintf(stderr, "%s\n", [error UTF8String]);
                return EXIT_FAILURE;
            }
            return EXIT_SUCCESS;
        }

        if (strcmp(argv[1], "--update") == 0) {
            if (argc < 5) return EXIT_FAILURE;

            NSString *target = [NSString stringWithUTF8String:argv[2]];

            waitForParentExit();

            runCommand(argc, argv, 5);

            char helper[PATH_MAX];
            if (realpath(argv[0], helper) != NULL) {
                update([NSString stringWithUTF8String:helper], target, [NSString stringWithUTF8String:argv[3]], [NSString stringWithUTF8String:argv[4]]);
            }

            [[NSWorkspace sharedWorkspace] launchApplication:target];
            return EXIT_SUCCESS;
        }

        waitForParentExit();

        runCommand(argc, argv, 2);

        NSString *pathToRelaunch = [NSString stringWithUTF8String:argv[1]];
        [[NSWorkspace sharedWorkspace] launchApplication:pathToRelaunch];
    }
    return EXIT_SUCCESS;
}
