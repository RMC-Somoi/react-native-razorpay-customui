#import <Foundation/Foundation.h>

#import "RZPSettlement.h"

NS_ASSUME_NONNULL_BEGIN

@interface RZPInteractiveOperationCoordinator : NSObject

@property (nonatomic, assign, readonly) BOOL hasActiveOperation;

- (instancetype)initWithTerminalCleanup:(nullable dispatch_block_t)terminalCleanup
    NS_DESIGNATED_INITIALIZER;
- (instancetype)init NS_UNAVAILABLE;

- (BOOL)claimSettlement:(RZPSettlement *)settlement;
- (void)hostDidDisappear;
- (void)invalidate;

@end

NS_ASSUME_NONNULL_END
